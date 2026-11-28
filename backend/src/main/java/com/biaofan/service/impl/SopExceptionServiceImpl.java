package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopExecution;
import com.biaofan.entity.SopException;
import com.biaofan.entity.User;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.exception.NotFoundException;
import com.biaofan.mapper.SopExecutionMapper;
import com.biaofan.mapper.SopExceptionMapper;
import com.biaofan.mapper.SopMapper;
import com.biaofan.mapper.UserMapper;
import com.biaofan.service.ExecutionScopeService;
import com.biaofan.service.NotificationService;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.SopExceptionService;
import com.biaofan.service.WebhookService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.Set;

/**
 * SOP异常服务实现类
 * 提供SOP执行过程中异常的上报、查询和处理功能
 * 上报异常后关联的执行记录状态更新为异常（abnormal），处理完成后若再无待处理异常则恢复为进行中
 *
 * 权限：
 * - 上报：仅执行人本人
 * - 处理：SOP 创建者、所在组织管理员或平台管理员
 */
@Service
@RequiredArgsConstructor
public class SopExceptionServiceImpl implements SopExceptionService {

    private final SopExceptionMapper exceptionMapper;
    private final SopExecutionMapper executionMapper;
    private final SopMapper sopMapper;
    private final UserMapper userMapper;
    private final WebhookService webhookService;
    private final NotificationService notificationService;
    private final OrganizationService organizationService;
    private final SopAccessService sopAccessService;
    private final ExecutionScopeService executionScopeService;

    /**
     * 上报SOP执行异常
     * @param reporterId 上报人ID（须为执行人）
     * @param executionId 关联的执行记录ID
     * @param type 异常类型
     * @param description 异常描述
     * @return 创建的异常记录
     */
    @Override
    @Transactional
    public SopException reportException(Long reporterId, Long executionId, String type, String description) {
        return reportException(reporterId, executionId, type, description, null, null);
    }

    @Override
    @Transactional
    public SopException reportException(Long reporterId, Long executionId, String type, String description,
                                        Integer stepIndex, List<String> imageUrls) {
        SopExecution exec = executionMapper.selectById(executionId);
        if (exec == null) throw new NotFoundException("执行记录不存在");
        if (!exec.getExecutorId().equals(reporterId)) {
            throw new ForbiddenException("无权上报该执行记录的异常");
        }
        if (!"in_progress".equals(exec.getStatus()) && !"pending".equals(exec.getStatus())) {
            throw new RuntimeException("执行已结束，不能上报异常");
        }
        if (description == null || description.isBlank()) {
            throw new RuntimeException("异常描述不能为空");
        }
        String exceptionType = type != null && !type.isBlank() ? type : "abnormal";

        // 更新执行状态为异常
        exec.setStatus("abnormal");
        exec.setUpdatedAt(LocalDateTime.now());
        executionMapper.updateById(exec);

        LocalDateTime now = LocalDateTime.now();
        SopException ex = new SopException();
        ex.setExecutionId(executionId);
        ex.setReporterId(reporterId);
        ex.setType(exceptionType);
        ex.setDescription(description);
        ex.setStepIndex(stepIndex != null && stepIndex > 0 ? stepIndex : null);
        ex.setImageUrls(toImageUrlsJson(imageUrls));
        ex.setStatus("pending");
        ex.setReportedAt(now);
        ex.setCreatedAt(now);
        ex.setUpdatedAt(now);
        exceptionMapper.insert(ex);

        Sop sop = sopMapper.selectById(exec.getSopId());
        String sopTitle = sop != null ? sop.getTitle() : "";

        // 站内通知：SOP 创建者与所在组织管理员
        notifyManagers(sop, reporterId, "exception_reported", "SOP 执行异常",
                "SOP《" + sopTitle + "》执行出现异常：" + description);

        // 发送 Webhook 通知
        webhookService.sendNotification(exec.getOrgId(), "SOP 执行异常提醒",
                "SOP 执行 ID: " + executionId + " 出现异常。\n类型: " + exceptionType + "\n描述: " + description);

        return ex;
    }

    /**
     * 查询所有异常记录（平台管理员用）
     * @param status 状态过滤（可选）
     * @return 异常记录列表
     */
    @Override
    public List<SopException> getExceptions(String status) {
        LambdaQueryWrapper<SopException> q = new LambdaQueryWrapper<SopException>()
                .orderByDesc(SopException::getCreatedAt);
        if (status != null && !status.isEmpty()) {
            q.eq(SopException::getStatus, status);
        }
        return exceptionMapper.selectList(q);
    }

    /**
     * 查询当前用户可处理的异常：SOP 由其创建，或所在组织由其担任管理员
     * @param userId 用户ID
     * @param status 状态过滤（可为空查全部）
     * @return 异常记录列表
     */
    @Override
    public List<com.biaofan.dto.ExceptionView> getManageableExceptions(Long userId, String status) {
        LambdaQueryWrapper<SopException> q = new LambdaQueryWrapper<SopException>()
                .inSql(SopException::getExecutionId, executionScopeService.manageableExecutionSubQuery(userId))
                .orderByDesc(SopException::getCreatedAt);
        if (status != null && !status.isEmpty()) {
            q.eq(SopException::getStatus, status);
        }
        List<SopException> list = exceptionMapper.selectList(q);
        if (list.isEmpty()) {
            return List.of();
        }

        // 批量补全 SOP 标题与人员昵称
        Set<Long> executionIds = list.stream().map(SopException::getExecutionId).collect(java.util.stream.Collectors.toSet());
        Map<Long, SopExecution> executionMap = executionMapper.selectBatchIds(executionIds).stream()
                .collect(java.util.stream.Collectors.toMap(SopExecution::getId, e -> e));
        Set<Long> sopIds = executionMap.values().stream()
                .map(SopExecution::getSopId).collect(java.util.stream.Collectors.toSet());
        Map<Long, Sop> sopMap = sopIds.isEmpty() ? Map.of()
                : sopMapper.selectBatchIds(sopIds).stream().collect(java.util.stream.Collectors.toMap(Sop::getId, s -> s));

        Set<Long> userIds = new java.util.HashSet<>();
        list.forEach(ex -> {
            userIds.add(ex.getReporterId());
            if (ex.getResolvedBy() != null) userIds.add(ex.getResolvedBy());
        });
        Map<Long, User> userMap = userMapper.selectBatchIds(userIds).stream()
                .collect(java.util.stream.Collectors.toMap(User::getId, u -> u));

        return list.stream().map(ex -> {
            SopExecution exec = executionMap.get(ex.getExecutionId());
            Sop sop = exec != null ? sopMap.get(exec.getSopId()) : null;
            User reporter = userMap.get(ex.getReporterId());
            User resolver = ex.getResolvedBy() != null ? userMap.get(ex.getResolvedBy()) : null;
            return com.biaofan.dto.ExceptionView.builder()
                    .id(ex.getId())
                    .stepIndex(ex.getStepIndex())
                    .executionId(ex.getExecutionId())
                    .sopId(sop != null ? sop.getId() : null)
                    .sopTitle(sop != null ? sop.getTitle() : null)
                    .type(ex.getType())
                    .description(ex.getDescription())
                    .imageUrls(ex.getImageUrls())
                    .status(ex.getStatus())
                    .resolution(ex.getResolution())
                    .reportedAt(ex.getReportedAt())
                    .resolvedAt(ex.getResolvedAt())
                    .reporterId(ex.getReporterId())
                    .reporterName(reporter != null ? reporter.getUsername() : null)
                    .resolvedBy(ex.getResolvedBy())
                    .resolvedByName(resolver != null ? resolver.getUsername() : null)
                    .build();
        }).collect(java.util.stream.Collectors.toList());
    }

    /**
     * 查询当前用户上报的异常记录
     * @param userId 用户ID（上报人）
     * @param status 状态过滤（可为空查全部）
     * @return 异常记录列表
     */
    @Override
    public List<SopException> getExceptionsByUser(Long userId, String status) {
        // H-05: 通过 reporterId 过滤，只返回当前用户的异常记录
        LambdaQueryWrapper<SopException> q = new LambdaQueryWrapper<SopException>()
                .eq(SopException::getReporterId, userId)
                .orderByDesc(SopException::getCreatedAt);
        if (status != null && !status.isEmpty()) {
            q.eq(SopException::getStatus, status);
        }
        return exceptionMapper.selectList(q);
    }

    /**
     * 获取异常记录，校验当前用户是否有权查看（上报人、执行人或可处理人）
     * @param userId 当前用户ID
     * @param id 异常记录ID
     * @return 异常记录
     */
    @Override
    public SopException getAccessible(Long userId, Long exceptionId) {
        SopException ex = exceptionMapper.selectById(exceptionId);
        if (ex == null) throw new NotFoundException("异常记录不存在");
        SopExecution exec = executionMapper.selectById(ex.getExecutionId());
        boolean involved = ex.getReporterId().equals(userId)
                || (exec != null && exec.getExecutorId().equals(userId));
        if (!involved) {
            assertCanManage(ex, userId);
        }
        return ex;
    }

    /**
     * 处理异常
     * @param id 异常记录ID
     * @param resolvedBy 处理人ID
     * @param resolution 处理说明
     */
    @Override
    @Transactional
    public void resolve(Long id, Long resolvedBy, String resolution) {
        SopException ex = exceptionMapper.selectById(id);
        if (ex == null) throw new NotFoundException("异常记录不存在");
        if (!"pending".equals(ex.getStatus())) throw new RuntimeException("该异常已处理");
        if (resolution == null || resolution.isBlank()) throw new RuntimeException("请填写处理说明");
        assertCanManage(ex, resolvedBy);

        LocalDateTime now = LocalDateTime.now();
        ex.setStatus("resolved");
        ex.setResolvedBy(resolvedBy);
        ex.setResolution(resolution);
        ex.setResolvedAt(now);
        ex.setUpdatedAt(now);
        exceptionMapper.updateById(ex);

        // 通知上报人
        notificationService.createAndDispatch(ex.getReporterId(), "exception_resolved", "异常已处理",
                "您上报的异常已处理。处理说明：" + resolution, "sop", null);

        // 该执行单已无待处理异常时，恢复为进行中，便于执行人继续
        Long pending = exceptionMapper.selectCount(
                new LambdaQueryWrapper<SopException>()
                        .eq(SopException::getExecutionId, ex.getExecutionId())
                        .eq(SopException::getStatus, "pending"));
        SopExecution exec = executionMapper.selectById(ex.getExecutionId());
        if ((pending == null || pending == 0) && exec != null && "abnormal".equals(exec.getStatus())) {
            exec.setStatus("in_progress");
            exec.setUpdatedAt(now);
            executionMapper.updateById(exec);
        }
    }

    /** 单次异常最多保存的照片数 */
    private static final int MAX_EXCEPTION_IMAGES = 9;

    /**
     * 校验并序列化现场照片地址
     * 只接受本站上传目录的相对地址或完整的 http(s) 地址
     */
    private String toImageUrlsJson(List<String> imageUrls) {
        if (imageUrls == null || imageUrls.isEmpty()) {
            return null;
        }
        List<String> valid = imageUrls.stream()
                .filter(url -> url != null && !url.isBlank())
                .map(String::trim)
                .filter(url -> url.startsWith("/uploads/") || url.startsWith("http://") || url.startsWith("https://"))
                .distinct()
                .toList();
        if (valid.isEmpty()) {
            return null;
        }
        if (valid.size() > MAX_EXCEPTION_IMAGES) {
            throw new RuntimeException("现场照片最多 " + MAX_EXCEPTION_IMAGES + " 张");
        }
        try {
            return new ObjectMapper().writeValueAsString(valid);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 校验是否有权处理该异常：SOP 创建者、所在组织管理员或平台管理员
     */
    private void assertCanManage(SopException ex, Long userId) {
        if (userId == null) {
            throw new ForbiddenException("无权处理该异常");
        }
        if (isPlatformAdmin(userId)) return;
        SopExecution exec = executionMapper.selectById(ex.getExecutionId());
        Sop sop = exec != null ? sopMapper.selectById(exec.getSopId()) : null;
        if (sop == null || !sopAccessService.canEdit(sop, userId)) {
            throw new ForbiddenException("无权处理该异常");
        }
    }

    private boolean isPlatformAdmin(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null || user.getRole() == null) return false;
        for (String role : user.getRole().split(",")) {
            if ("admin".equalsIgnoreCase(role.trim())) return true;
        }
        return false;
    }

    /**
     * 向 SOP 创建者及所在组织管理员发送站内通知（排除 excludeUserId）
     */
    private void notifyManagers(Sop sop, Long excludeUserId, String type, String title, String content) {
        Set<Long> recipients = new LinkedHashSet<>();
        if (sop != null) {
            if (sop.getUserId() != null) recipients.add(sop.getUserId());
            if (sop.getOrgId() != null) recipients.addAll(organizationService.listAdmins(sop.getOrgId()));
        }
        recipients.remove(excludeUserId);
        for (Long recipient : recipients) {
            notificationService.createAndDispatch(recipient, type, title, content,
                    "sop", sop != null ? sop.getId() : null);
        }
    }
}
