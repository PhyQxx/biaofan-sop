package com.biaofan.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.dto.Result;
import com.biaofan.entity.AdminAuditLog;
import com.biaofan.entity.AiCallLog;
import com.biaofan.entity.Organization;
import com.biaofan.entity.User;
import com.biaofan.mapper.AdminAuditLogMapper;
import com.biaofan.mapper.AiCallLogMapper;
import com.biaofan.mapper.OrganizationMapper;
import com.biaofan.mapper.OrganizationMemberMapper;
import com.biaofan.mapper.UserMapper;
import com.biaofan.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 平台管理后台（4.9）：用户管理、组织列表、审计日志、AI 用量统计
 * 所有接口仅平台管理员可用
 */
@RestController
@RequestMapping("/api/admin/platform")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminPlatformController {

    private final UserMapper userMapper;
    private final UserService userService;
    private final BCryptPasswordEncoder passwordEncoder;
    private final OrganizationMapper organizationMapper;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final AdminAuditLogMapper auditLogMapper;
    private final AiCallLogMapper aiCallLogMapper;

    // ========== 用户管理 ==========

    /**
     * 用户列表（分页 + 手机号/昵称搜索）
     */
    @GetMapping("/users")
    public Result<Map<String, Object>> listUsers(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (size > 100) size = 100;
        LambdaQueryWrapper<User> q = new LambdaQueryWrapper<User>().orderByDesc(User::getId);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            q.and(w -> w.like(User::getUsername, kw).or().like(User::getPhone, kw));
        }
        Page<User> result = userMapper.selectPage(new Page<>(page, size), q);
        // 不返回密码；组织数按用户批量统计太重，列表页不展示
        result.getRecords().forEach(u -> u.setPassword(null));
        return Result.ok(Map.of("records", result.getRecords(), "total", result.getTotal()));
    }

    /**
     * 设置用户平台角色（admin / user）
     */
    @PutMapping("/users/{id}/role")
    public Result<Void> setRole(
            @AuthenticationPrincipal Long adminId,
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        String role = body.get("role");
        if (!"admin".equals(role) && !"user".equals(role)) {
            return Result.fail(400, "角色只能是 admin 或 user");
        }
        if (id.equals(adminId)) {
            return Result.fail(400, "不能修改自己的角色");
        }
        User user = userMapper.selectById(id);
        if (user == null) return Result.fail(404, "用户不存在");
        user.setRole(role);
        userMapper.updateById(user);
        return Result.ok();
    }

    /**
     * 封禁 / 解封用户（封禁后无法登录）
     */
    @PutMapping("/users/{id}/status")
    public Result<Void> setStatus(
            @AuthenticationPrincipal Long adminId,
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        String status = body.get("status");
        if (!"active".equals(status) && !"banned".equals(status)) {
            return Result.fail(400, "状态只能是 active 或 banned");
        }
        if (id.equals(adminId)) {
            return Result.fail(400, "不能封禁自己");
        }
        User user = userMapper.selectById(id);
        if (user == null) return Result.fail(404, "用户不存在");
        user.setStatus(status);
        userMapper.updateById(user);
        return Result.ok();
    }

    /**
     * 重置用户密码
     */
    @PutMapping("/users/{id}/reset-password")
    public Result<Void> resetPassword(
            @AuthenticationPrincipal Long adminId,
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        String newPassword = body.get("newPassword");
        if (newPassword == null || newPassword.length() < 6) {
            return Result.fail(400, "新密码至少6位");
        }
        User user = userMapper.selectById(id);
        if (user == null) return Result.fail(404, "用户不存在");
        user.setPassword(passwordEncoder.encode(newPassword));
        userMapper.updateById(user);
        return Result.ok();
    }

    // ========== 组织列表 ==========

    /**
     * 全部组织（含成员数，按创建时间倒序）
     */
    @GetMapping("/organizations")
    public Result<Map<String, Object>> listOrganizations(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (size > 100) size = 100;
        LambdaQueryWrapper<Organization> q = new LambdaQueryWrapper<Organization>().orderByDesc(Organization::getId);
        if (keyword != null && !keyword.isBlank()) {
            q.like(Organization::getName, keyword.trim());
        }
        Page<Organization> result = organizationMapper.selectPage(new Page<>(page, size), q);
        List<Long> orgIds = result.getRecords().stream().map(Organization::getId).toList();
        Map<Long, Long> memberCounts = orgIds.isEmpty() ? Map.of()
                : organizationMemberMapper.selectList(
                        new LambdaQueryWrapper<com.biaofan.entity.OrganizationMember>()
                                .in(com.biaofan.entity.OrganizationMember::getOrgId, orgIds))
                        .stream()
                        .collect(Collectors.groupingBy(com.biaofan.entity.OrganizationMember::getOrgId, Collectors.counting()));

        List<Map<String, Object>> orgs = result.getRecords().stream().map(o -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", o.getId());
            item.put("name", o.getName());
            item.put("ownerId", o.getOwnerId());
            item.put("status", o.getStatus());
            item.put("memberCount", memberCounts.getOrDefault(o.getId(), 0L));
            item.put("createdAt", o.getCreatedAt());
            return item;
        }).toList();
        return Result.ok(Map.of("records", orgs, "total", result.getTotal()));
    }

    /**
     * 停用 / 启用组织（停用后拒绝邀请码加入与加入申请）
     */
    @PutMapping("/organizations/{id}/status")
    public Result<Void> setOrgStatus(
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        String status = body.get("status");
        if (!"active".equals(status) && !"disabled".equals(status)) {
            return Result.fail(400, "状态只能是 active 或 disabled");
        }
        Organization org = organizationMapper.selectById(id);
        if (org == null) return Result.fail(404, "组织不存在");
        org.setStatus(status);
        organizationMapper.updateById(org);
        return Result.ok();
    }

    // ========== 审计日志 ==========

    /**
     * 管理员操作审计日志（分页）
     */
    @GetMapping("/audit-logs")
    public Result<Map<String, Object>> auditLogs(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (size > 100) size = 100;
        Page<AdminAuditLog> result = auditLogMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<AdminAuditLog>().orderByDesc(AdminAuditLog::getId));
        // 批量补管理员昵称
        Set<Long> adminIds = result.getRecords().stream()
                .map(AdminAuditLog::getAdminId).collect(Collectors.toSet());
        Map<Long, User> adminMap = adminIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(adminIds).stream().collect(Collectors.toMap(User::getId, u -> u));
        result.getRecords().forEach(entry -> {
            User admin = adminMap.get(entry.getAdminId());
            entry.setDetails(entry.getDetails()); // 保留
            entry.setAdminName(admin != null ? admin.getUsername() : null);
        });
        return Result.ok(Map.of("records", result.getRecords(), "total", result.getTotal()));
    }

    // ========== AI 用量统计 ==========

    /**
     * AI 调用用量：按天汇总 + 按用户汇总（最近 N 天）
     */
    @GetMapping("/ai-usage")
    public Result<Map<String, Object>> aiUsage(@RequestParam(defaultValue = "30") int days) {
        if (days > 365) days = 365;
        LocalDateTime since = LocalDateTime.now().minusDays(days);
        List<Map<String, Object>> byDay = aiCallLogMapper.sumByDay(since);
        List<Map<String, Object>> byUserRaw = aiCallLogMapper.sumByUser(since);

        // 按用户汇总补昵称
        Set<Long> userIds = byUserRaw.stream()
                .map(row -> ((Number) row.get("userId")).longValue()).collect(Collectors.toSet());
        Map<Long, User> userMap = userIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(userIds).stream().collect(Collectors.toMap(User::getId, u -> u));
        List<Map<String, Object>> byUser = byUserRaw.stream().map(row -> {
            Long userId = ((Number) row.get("userId")).longValue();
            User user = userMap.get(userId);
            return Map.of(
                    "userId", userId,
                    "username", user != null ? user.getUsername() : "用户" + userId,
                    "calls", row.get("calls"),
                    "lastCallAt", row.get("lastCallAt"));
        }).toList();

        return Result.ok(Map.of(
                "days", days,
                "totalCalls", byDay.stream().mapToLong(row -> ((Number) row.get("calls")).longValue()).sum(),
                "byDay", byDay,
                "byUser", byUser));
    }
}
