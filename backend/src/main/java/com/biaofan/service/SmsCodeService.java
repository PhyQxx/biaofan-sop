package com.biaofan.service;

import com.biaofan.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;

/**
 * 短信验证码服务
 * 验证码存于 Redis，5 分钟有效；同一手机号 60 秒内只能发送一次；校验错误 5 次后作废，防止暴力枚举
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SmsCodeService {

    private static final String CODE_PREFIX = "sms:code:";
    private static final String RATE_PREFIX = "sms:rate:";
    private static final String ATTEMPT_PREFIX = "sms:code:attempts:";
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration CODE_TTL = Duration.ofMinutes(5);
    private static final Duration RATE_TTL = Duration.ofSeconds(60);
    private static final Duration ATTEMPT_TTL = Duration.ofMinutes(5);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final StringRedisTemplate redisTemplate;

    /**
     * 开发联调时可开启：把验证码打到日志里（未接入短信网关时只能这样拿到验证码）。
     * 生产环境必须保持关闭。
     */
    @Value("${sms.dev-log-code:false}")
    private boolean devLogCode;

    /**
     * 生成并"发送"验证码，60 秒内重复发送抛出异常
     * <p>TODO: 生产环境应在此调用短信网关</p>
     */
    public void send(String phone) {
        Boolean first = redisTemplate.opsForValue().setIfAbsent(RATE_PREFIX + phone, "1", RATE_TTL);
        if (!Boolean.TRUE.equals(first)) {
            throw new BadRequestException("验证码发送过于频繁，请60秒后重试");
        }
        String code = String.format("%06d", SECURE_RANDOM.nextInt(1000000));
        redisTemplate.opsForValue().set(CODE_PREFIX + phone, code, CODE_TTL);
        // 新验证码生效后，清零此前的错误计数
        redisTemplate.delete(ATTEMPT_PREFIX + phone);
        String maskedPhone = phone.substring(0, 3) + "****" + phone.substring(7);
        log.info("[SMS] 发送验证码 to {}", maskedPhone);
        if (devLogCode) {
            log.warn("[SMS][DEV] 手机号 {} 的验证码：{}", maskedPhone, code);
        }
    }

    /**
     * 校验验证码，通过后立即作废（防止重复使用）
     */
    public void verify(String phone, String code) {
        if (phone == null || code == null || code.isBlank()) {
            throw new BadRequestException("验证码不能为空");
        }
        String codeKey = CODE_PREFIX + phone;
        String attemptKey = ATTEMPT_PREFIX + phone;
        String cachedCode = redisTemplate.opsForValue().get(codeKey);
        if (cachedCode == null) {
            throw new BadRequestException("验证码错误或已过期");
        }
        if (!cachedCode.equals(code)) {
            Long attempts = redisTemplate.opsForValue().increment(attemptKey);
            if (attempts != null && attempts == 1) {
                redisTemplate.expire(attemptKey, ATTEMPT_TTL);
            }
            if (attempts != null && attempts >= MAX_ATTEMPTS) {
                // 错误次数超限，作废验证码
                redisTemplate.delete(codeKey);
                redisTemplate.delete(attemptKey);
            }
            throw new BadRequestException("验证码错误或已过期");
        }
        redisTemplate.delete(codeKey);
        redisTemplate.delete(attemptKey);
    }
}
