package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.entity.AuthRefreshToken;
import com.biaofan.entity.User;
import com.biaofan.dto.LoginRequest;
import com.biaofan.dto.RefreshTokenRequest;
import com.biaofan.dto.RegisterRequest;
import com.biaofan.mapper.AuthRefreshTokenMapper;
import com.biaofan.mapper.UserMapper;
import com.biaofan.exception.BadRequestException;
import com.biaofan.exception.NotFoundException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import com.biaofan.service.SmsCodeService;
import com.biaofan.service.UserService;
import com.biaofan.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 用户服务实现类
 * 提供用户登录、注册、资料管理、密码及手机号修改等功能
 * 密码使用BCrypt加密，短信验证码存储在Redis中
 *
 * @author biaofan
 */

/**
 * 用户服务实现
 * - 用户注册（手机号验证码）
 * - 用户信息查询/更新
 * - 管理员对用户角色的修改
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserMapper userMapper;
    private final AuthRefreshTokenMapper authRefreshTokenMapper;
    private final JwtUtil jwtUtil;
    // H-15 / M-08: 注入 BCryptPasswordEncoder Bean，而非重复创建
    private final BCryptPasswordEncoder passwordEncoder;
    private final StringRedisTemplate redisTemplate;
    private final SmsCodeService smsCodeService;
    private static final int REFRESH_TOKEN_TTL_DAYS = 7;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCKOUT_DURATION = Duration.ofMinutes(15);

    /**
     * 用户登录
     * @param req 包含手机号和密码的登录请求
     * @return JWT token字符串
     */
    @Override
    public String login(LoginRequest req) {
        String key = "failed_login:" + req.getPhone();

        // Check if locked
        String failedCount = redisTemplate.opsForValue().get(key);
        if (failedCount != null && Integer.parseInt(failedCount) >= MAX_FAILED_ATTEMPTS) {
            throw new BadRequestException("账号已锁定，请15分钟后再试");
        }

        try {
            User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, req.getPhone())
            );
            // 账号不存在与密码错误使用相同提示，避免被用来枚举手机号
            if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPassword())) {
                throw new BadRequestException("手机号或密码错误");
            }
            if ("banned".equals(user.getStatus())) {
                throw new BadRequestException("账号已被封禁，请联系管理员");
            }
            // Login success - clear failed attempts
            redisTemplate.delete(key);
            return jwtUtil.generateToken(user.getId(), user.getUsername());
        } catch (RuntimeException e) {
            // Login failed - increment counter (atomic)
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1) {
                redisTemplate.expire(key, LOCKOUT_DURATION);
            }
            throw e;
        }
    }

    /**
     * 用户登录（带刷新令牌）
     * @param req 包含手机号和密码的登录请求
     * @return 包含token、refreshToken和expiresIn的Map
     */
    @Override
    public Map<String, Object> loginWithRefreshToken(LoginRequest req) {
        String key = "failed_login:" + req.getPhone();

        // Check if locked
        String failedCount = redisTemplate.opsForValue().get(key);
        if (failedCount != null && Integer.parseInt(failedCount) >= MAX_FAILED_ATTEMPTS) {
            throw new BadRequestException("账号已锁定，请15分钟后再试");
        }

        try {
        User user = userMapper.selectOne(
            new LambdaQueryWrapper<User>().eq(User::getPhone, req.getPhone())
        );
        // 账号不存在与密码错误使用相同提示，避免被用来枚举手机号
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPassword())) {
            throw new BadRequestException("手机号或密码错误");
        }
        if ("banned".equals(user.getStatus())) {
            throw new BadRequestException("账号已被封禁，请联系管理员");
        }

        // Login success - clear failed attempts
        redisTemplate.delete(key);

        // 生成 access token
        String token = jwtUtil.generateToken(user.getId(), user.getUsername());

        // 生成 refresh token (UUID)
        String refreshToken = UUID.randomUUID().toString().replace("-", "");

        // 存储 refresh token 到数据库
        AuthRefreshToken rt = new AuthRefreshToken();
        rt.setUserId(user.getId());
        rt.setToken(refreshToken);
        rt.setExpiresAt(LocalDateTime.now().plusDays(REFRESH_TOKEN_TTL_DAYS));
        rt.setCreatedAt(LocalDateTime.now());
        authRefreshTokenMapper.insert(rt);

        return Map.of(
            "token", token,
            "refreshToken", refreshToken,
            "expiresIn", 86400000  // 24小时，单位毫秒
        );
        } catch (RuntimeException e) {
            // Login failed - increment counter (atomic)
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1) {
                redisTemplate.expire(key, LOCKOUT_DURATION);
            }
            throw e;
        }
    }

    /**
     * 刷新访问令牌
     * @param refreshToken 刷新令牌
     * @return 新的token、refreshToken和expiresIn
     */
    @Override
    public Map<String, Object> refreshToken(String refreshToken) {
        // 查询 refresh token
        AuthRefreshToken rt = authRefreshTokenMapper.selectOne(
            new LambdaQueryWrapper<AuthRefreshToken>()
                .eq(AuthRefreshToken::getToken, refreshToken)
        );

        if (rt == null) {
            throw new BadCredentialsException("无效的刷新令牌");
        }

        // 查询用户
        User user = userMapper.selectById(rt.getUserId());
        if (user == null) {
            throw new BadCredentialsException("用户不存在");
        }

        // Atomic: consume valid (not expired) token, prevents reuse
        int deleted = authRefreshTokenMapper.delete(
            new LambdaQueryWrapper<AuthRefreshToken>()
                .eq(AuthRefreshToken::getToken, refreshToken)
                .ge(AuthRefreshToken::getExpiresAt, LocalDateTime.now())
        );
        if (deleted == 0) {
            throw new BadCredentialsException("刷新令牌已过期");
        }

        // 生成新的 access token
        String newToken = jwtUtil.generateToken(user.getId(), user.getUsername());

        // 生成新的 refresh token
        String newRefreshToken = UUID.randomUUID().toString().replace("-", "");

        // 存储新的 refresh token
        AuthRefreshToken newRt = new AuthRefreshToken();
        newRt.setUserId(user.getId());
        newRt.setToken(newRefreshToken);
        newRt.setExpiresAt(LocalDateTime.now().plusDays(REFRESH_TOKEN_TTL_DAYS));
        newRt.setCreatedAt(LocalDateTime.now());
        authRefreshTokenMapper.insert(newRt);

        return Map.of(
            "token", newToken,
            "refreshToken", newRefreshToken,
            "expiresIn", 86400000  // 24小时，单位毫秒
        );
    }

    /**
     * 用户注册
     * @param req 包含用户名、手机号、密码的注册请求
     */
    @Override
    public void register(RegisterRequest req) {
        User exist = userMapper.selectOne(
            new LambdaQueryWrapper<User>().eq(User::getPhone, req.getPhone())
        );
        if (exist != null) {
            throw new BadRequestException("手机号已被注册");
        }
        User user = new User();
        user.setUsername(req.getUsername());
        user.setPhone(req.getPhone());
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        userMapper.insert(user);
    }

    /**
     * 根据ID查询用户
     * @param id 用户ID
     * @return 用户实体，未找到返回null
     */
    @Override
    public User getUserById(Long id) {
        return userMapper.selectById(id);
    }

    /**
     * 根据手机号查询用户
     * @param phone 手机号
     * @return 用户实体，未找到返回null
     */
    @Override
    public User getUserByPhone(String phone) {
        return userMapper.selectOne(
            new LambdaQueryWrapper<User>().eq(User::getPhone, phone)
        );
    }

    /**
     * 更新用户昵称
     * @param userId 用户ID
     * @param username 新昵称，不能为空
     */
    @Override
    public void updateProfile(Long userId, String username) {
        User user = userMapper.selectById(userId);
        if (user == null) throw new NotFoundException("用户不存在");
        if (username == null || username.isBlank()) throw new BadRequestException("用户名不能为空");
        user.setUsername(username);
        userMapper.updateById(user);
    }

    /**
     * 修改密码
     * @param userId 用户ID
     * @param oldPassword 旧密码，需校验正确
     * @param newPassword 新密码，至少6位
     */
    @Override
    public void updatePassword(Long userId, String oldPassword, String newPassword) {
        User user = userMapper.selectById(userId);
        if (user == null) throw new NotFoundException("用户不存在");
        if (!passwordEncoder.matches(oldPassword, user.getPassword())) throw new BadRequestException("旧密码错误");
        if (newPassword == null || newPassword.length() < 6) throw new BadRequestException("新密码至少6位");
        user.setPassword(passwordEncoder.encode(newPassword));
        userMapper.updateById(user);

        // Invalidate all refresh tokens for this user
        authRefreshTokenMapper.delete(
            new LambdaQueryWrapper<AuthRefreshToken>()
                .eq(AuthRefreshToken::getUserId, userId)
        );
    }

    /**
     * 忘记密码：验证码校验通过后重置密码，并使所有 refresh token 失效
     */
    @Override
    public void resetPassword(String phone, String code, String newPassword) {
        smsCodeService.verify(phone, code);
        User user = getUserByPhone(phone);
        if (user == null) {
            throw new NotFoundException("用户不存在");
        }
        if (newPassword == null || newPassword.length() < 6) {
            throw new BadRequestException("新密码至少6位");
        }
        if ("banned".equals(user.getStatus())) {
            throw new BadRequestException("账号已被封禁，请联系管理员");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        userMapper.updateById(user);
        authRefreshTokenMapper.delete(
                new LambdaQueryWrapper<AuthRefreshToken>().eq(AuthRefreshToken::getUserId, user.getId()));
    }

    /**
     * 修改手机号（带验证码）
     * @param userId 用户ID
     * @param phone 新手机号
     * @param code 短信验证码，从Redis中校验
     */
    // H-13: updatePhone 增加验证码校验
    @Override
    public void updatePhone(Long userId, String phone, String code) {
        User user = userMapper.selectById(userId);
        if (user == null) throw new NotFoundException("用户不存在");
        if (phone == null || !phone.matches("^1[3-9]\\d{9}$")) throw new BadRequestException("手机号格式不正确");
        // 新手机号不能已被其他账号占用
        Long used = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getPhone, phone).ne(User::getId, userId));
        if (used != null && used > 0) throw new BadRequestException("该手机号已被其他账号使用");
        // 验证码校验（校验通过即作废）
        smsCodeService.verify(phone, code);
        user.setPhone(phone);
        userMapper.updateById(user);
    }

    /**
     * 修改手机号（无验证码，已过时）
     * @deprecated 使用带验证码的updatePhone方法
     */
    // 保持旧签名兼容（无验证码），标记为过时
    @Override
    public void updatePhone(Long userId, String phone) {
        // H-13: 旧的无验证码方法已不安全，重定向到带验证码的方法
        throw new BadRequestException("修改手机号需要验证码，请使用带验证码的接口");
    }
}
