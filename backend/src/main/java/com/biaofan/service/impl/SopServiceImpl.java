package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.entity.*;
import com.biaofan.dto.SopRequest;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.exception.NotFoundException;
import com.biaofan.mapper.*;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.SopService;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.NotificationService;
import com.biaofan.service.SopIndexingService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * SOP（标准操作程序）服务实现类
 * 提供SOP的创建、更新、删除、发布及审核管理
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SopServiceImpl implements SopService {

    private final SopMapper sopMapper;
    private final SopVersionMapper versionMapper;
    private final SopExecutionMapper executionMapper;
    private final ExecutionStepRecordMapper stepRecordMapper;
    private final ExecutionStatMapper executionStatMapper;
    private final ScheduleTaskMapper scheduleTaskMapper;
    private final SopDraftMapper draftMapper;
    private final SopExceptionMapper exceptionMapper;
    private final SopApprovalRecordMapper approvalRecordMapper;
    private final OrganizationMapper organizationMapper;
    private final OrganizationService organizationService;
    private final SopAccessService sopAccessService;
    private final NotificationService notificationService;
    private final com.biaofan.service.WebhookService webhookService;
    private final SopIndexingService sopIndexingService;
    private final ObjectMapper objectMapper;

    /** 共享范围取值：private 仅本组织，sub_shared 包含下级组织 */
    private static final Set<String> SHARE_SCOPES = Set.of("private", "sub_shared");
    /** 执行周期取值：none 不生成周期实例 */
    private static final Set<String> PERIODS = Set.of("none", "daily", "weekly", "monthly", "yearly");

    @Override
    public IPage<Sop> getMySops(Long userId, Long orgId, int page, int size, String keyword, String category, String status) {
        Page<Sop> p = new Page<>(page, size);
        LambdaQueryWrapper<Sop> q = new LambdaQueryWrapper<Sop>()
                .orderByDesc(Sop::getUpdatedAt);
        // SOP 库页面的搜索与筛选
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            q.and(w -> w.like(Sop::getTitle, kw).or().like(Sop::getDescription, kw));
        }
        if (category != null && !category.isBlank()) {
            q.eq(Sop::getCategory, category);
        }
        if (status != null && !status.isBlank()) {
            q.eq(Sop::getStatus, status);
        }
                
        if (orgId == null) {
            q.eq(Sop::getUserId, userId);
            q.isNull(Sop::getOrgId);
        } else {
            // 支持层级查询：本组织 SOP + 父级共享 SOP
            Organization currentOrg = organizationMapper.selectById(orgId);
            if (currentOrg != null && currentOrg.getParentId() != null) {
                // 解析路径中的所有父级 ID (路径格式通常为 ,1,5,10,)
                List<Long> parentIds = java.util.Arrays.stream(currentOrg.getPath().split(","))
                        .filter(s -> !s.isBlank())
                        .map(Long::valueOf)
                        .filter(id -> !id.equals(orgId))
                        .collect(java.util.stream.Collectors.toList());
                
                if (!parentIds.isEmpty()) {
                    q.and(wrapper -> wrapper
                        .eq(Sop::getOrgId, orgId)
                        .or(w -> w.in(Sop::getOrgId, parentIds).eq(Sop::getShareScope, "sub_shared"))
                    );
                } else {
                    q.eq(Sop::getOrgId, orgId);
                }
            } else {
                q.eq(Sop::getOrgId, orgId);
            }
        }
        
        return sopMapper.selectPage(p, q);
    }

    @Override
    public Sop getById(Long id, Long userId) {
        // 个人 SOP 仅创建者可见；组织 SOP 需为成员（或上级组织共享的 SOP）
        return sopAccessService.getVisibleSop(id, userId);
    }

    @Override
    @Transactional
    public Sop create(Long userId, Long orgId, SopRequest req) {
        if (orgId != null && !organizationService.isMember(userId, orgId)) {
            throw new ForbiddenException("您不是该组织的成员");
        }
        validateShareScope(req.getShareScope());
        validateContent(req.getContent());
        Sop sop = new Sop();
        sop.setUserId(userId);
        sop.setOrgId(orgId);
        fillSop(sop, req);
        if (orgId == null) {
            sop.setShareScope("private");
        }
        sop.setVersion(1);
        sop.setStatus("draft");
        sopMapper.insert(sop);

        createVersionSnapshot(sop, userId, "初始版本");
        return sop;
    }

    @Override
    @Transactional
    public void update(Long id, Long userId, SopRequest req) {
        Sop sop = getById(id, userId);
        sopAccessService.assertCanEdit(sop, userId);
        if ("pending_review".equals(sop.getStatus())) {
            throw new RuntimeException("处于审核中的 SOP 不允许修改");
        }
        validateShareScope(req.getShareScope());
        validateContent(req.getContent());
        boolean wasPublished = "published".equals(sop.getStatus());
        fillSop(sop, req);
        if (sop.getOrgId() == null) {
            sop.setShareScope("private");
        } else if (wasPublished && !organizationService.isAdmin(userId, sop.getOrgId())) {
            // 已发布的组织 SOP 被普通成员修改：退回草稿，需重新提交审核，
            // 避免审核通过后内容被原地替换
            sop.setStatus("draft");
            sop.setUpdatedAt(LocalDateTime.now());
        }
        boolean staysPublished = wasPublished && "published".equals(sop.getStatus());
        if (staysPublished) {
            // 线上内容发生变化即生成新版本：进行中的执行继续使用开始时固化的版本，不受影响
            sop.setVersion(sop.getVersion() == null ? 2 : sop.getVersion() + 1);
            sop.setUpdatedAt(LocalDateTime.now());
        }
        sopMapper.updateById(sop);
        if (staysPublished) {
            createVersionSnapshot(sop, userId, "编辑已发布版本");
            sopIndexingService.indexSop(id);
        } else if (wasPublished) {
            // 退回草稿后从知识库索引中移除
            sopIndexingService.unindexSop(id);
        }
    }

    @Override
    @Transactional
    public void delete(Long id, Long userId) {
        Sop sop = getById(id, userId);
        if (!sopAccessService.canEdit(sop, userId)) {
            throw new ForbiddenException("无权删除该SOP");
        }

        List<Long> executionIds = executionMapper.selectList(
                new LambdaQueryWrapper<SopExecution>().eq(SopExecution::getSopId, id)
        ).stream().map(SopExecution::getId).collect(java.util.stream.Collectors.toList());
        if (!executionIds.isEmpty()) {
            stepRecordMapper.delete(
                    new LambdaQueryWrapper<ExecutionStepRecord>().in(ExecutionStepRecord::getExecutionId, executionIds)
            );
            exceptionMapper.delete(
                    new LambdaQueryWrapper<SopException>().in(SopException::getExecutionId, executionIds)
            );
        }

        executionMapper.delete(new LambdaQueryWrapper<SopExecution>().eq(SopExecution::getSopId, id));
        executionStatMapper.delete(new LambdaQueryWrapper<ExecutionStat>().eq(ExecutionStat::getSopId, id));
        versionMapper.delete(new LambdaQueryWrapper<SopVersion>().eq(SopVersion::getSopId, id));
        scheduleTaskMapper.delete(new LambdaQueryWrapper<ScheduleTask>().eq(ScheduleTask::getSopId, id));
        draftMapper.delete(new LambdaQueryWrapper<SopDraft>().eq(SopDraft::getSopId, id));

        sopMapper.deleteById(id);
        sopIndexingService.unindexSop(id);
    }

    @Override
    @Transactional
    public void publish(Long id, Long userId) {
        publish(id, userId, "发布版本");
    }

    @Override
    @Transactional
    public void publish(Long id, Long userId, String changeSummary) {
        Sop sop = getById(id, userId);
        
        if (sop.getOrgId() != null) {
            throw new RuntimeException("组织 SOP 必须经过审核后发布");
        }

        sop.setStatus("published");
        sop.setPublishedAt(LocalDateTime.now());
        sop.setVersion(sop.getVersion() == null ? 1 : sop.getVersion() + 1);
        sopMapper.updateById(sop);

        createVersionSnapshot(sop, userId, changeSummary != null && !changeSummary.isBlank() ? changeSummary : "发布版本");
        sopIndexingService.indexSop(id);
    }

    @Override
    @Transactional
    public void submitForReview(Long id, Long userId) {
        Sop sop = sopMapper.selectById(id);
        if (sop == null) throw new RuntimeException("SOP不存在");
        if (!sop.getUserId().equals(userId)) throw new RuntimeException("仅所有者可提交审核");
        if (sop.getOrgId() == null) throw new RuntimeException("个人 SOP 无需审核");
        
        sop.setStatus("pending_review");
        sop.setUpdatedAt(LocalDateTime.now());
        sopMapper.updateById(sop);
        
        SopApprovalRecord record = new SopApprovalRecord();
        record.setSopId(id);
        record.setOrgId(sop.getOrgId());
        record.setSubmitterId(userId);
        record.setStatus("pending");
        record.setCreatedAt(LocalDateTime.now());
        approvalRecordMapper.insert(record);

        // 通知组织管理员
        List<Long> admins = organizationService.listAdmins(sop.getOrgId());
        for (Long adminId : admins) {
            notificationService.createAndDispatch(
                adminId,
                "sop_review_requested",
                "SOP 审核申请",
                "成员提交了新的 SOP《" + sop.getTitle() + "》，请及时审核。",
                "sop",
                id
            );
        }
        
        webhookService.sendNotification(sop.getOrgId(), "SOP 审核申请", 
                "成员提交了新的 SOP《" + sop.getTitle() + "》，请及时审核。");
    }

    @Override
    @Transactional
    public void approve(Long id, Long reviewerId, String comment) {
        Sop sop = sopMapper.selectById(id);
        if (sop == null) throw new RuntimeException("SOP不存在");
        if (!"pending_review".equals(sop.getStatus())) throw new RuntimeException("SOP不在待审核状态");
        
        if (!organizationService.isAdmin(reviewerId, sop.getOrgId())) {
            throw new ForbiddenException("无权审核该组织的 SOP");
        }
        
        sop.setStatus("published");
        sop.setPublishedAt(LocalDateTime.now());
        sop.setUpdatedAt(LocalDateTime.now());
        sop.setVersion(sop.getVersion() == null ? 1 : sop.getVersion() + 1);
        sopMapper.updateById(sop);
        
        createVersionSnapshot(sop, reviewerId, "审核通过并自动发布");
        sopIndexingService.indexSop(id);

        SopApprovalRecord record = approvalRecordMapper.selectOne(
            new LambdaQueryWrapper<SopApprovalRecord>()
                .eq(SopApprovalRecord::getSopId, id)
                .eq(SopApprovalRecord::getStatus, "pending")
                .orderByDesc(SopApprovalRecord::getCreatedAt)
                .last("LIMIT 1")
        );
        if (record != null) {
            record.setReviewerId(reviewerId);
            record.setStatus("approved");
            record.setComment(comment);
            record.setReviewedAt(LocalDateTime.now());
            approvalRecordMapper.updateById(record);
        }

        // 通知创建者
        notificationService.createAndDispatch(
            sop.getUserId(),
            "sop_approved",
            "SOP 审核通过",
            "您的 SOP《" + sop.getTitle() + "》已审核通过并发布。",
            "sop",
            id
        );

        webhookService.sendNotification(sop.getOrgId(), "SOP 审核通过", 
                "SOP《" + sop.getTitle() + "》已审核通过并发布。");
    }

    @Override
    @Transactional
    public void reject(Long id, Long reviewerId, String comment) {
        Sop sop = sopMapper.selectById(id);
        if (sop == null) throw new RuntimeException("SOP不存在");
        if (!"pending_review".equals(sop.getStatus())) throw new RuntimeException("SOP不在待审核状态");

        if (!organizationService.isAdmin(reviewerId, sop.getOrgId())) {
            throw new ForbiddenException("无权审核该组织的 SOP");
        }

        sop.setStatus("rejected");
        sop.setUpdatedAt(LocalDateTime.now());
        sopMapper.updateById(sop);

        SopApprovalRecord record = approvalRecordMapper.selectOne(
            new LambdaQueryWrapper<SopApprovalRecord>()
                .eq(SopApprovalRecord::getSopId, id)
                .eq(SopApprovalRecord::getStatus, "pending")
                .orderByDesc(SopApprovalRecord::getCreatedAt)
                .last("LIMIT 1")
        );
        if (record != null) {
            record.setReviewerId(reviewerId);
            record.setStatus("rejected");
            record.setComment(comment);
            record.setReviewedAt(LocalDateTime.now());
            approvalRecordMapper.updateById(record);
        }

        // 通知创建者
        notificationService.createAndDispatch(
            sop.getUserId(),
            "sop_rejected",
            "SOP 审核驳回",
            "您的 SOP《" + sop.getTitle() + "》已被驳回。意见：" + (comment != null ? comment : "无"),
            "sop",
            id
        );
    }

    /**
     * 回收站：当前用户创建的、已软删除的 SOP 列表（4.8）
     */
    @Override
    public List<Sop> getRecycleBin(Long userId) {
        // 创建者视角 + 组织管理员视角（4.8 补全）
        return sopMapper.selectDeletedVisible(userId, organizationService.listAdminOrgIds(userId));
    }

    /**
     * 回收站恢复（仅 SOP 创建者）
     */
    @Override
    @Transactional
    public void restoreFromRecycleBin(Long userId, Long sopId) {
        Sop sop = sopMapper.selectDeletedById(sopId);
        if (sop == null) throw new NotFoundException("回收站中不存在该 SOP");
        // 创建者或所在组织管理员可恢复
        if (!userId.equals(sop.getUserId()) && !sopAccessService.canEdit(sop, userId)) {
            throw new ForbiddenException("无权恢复该 SOP");
        }
        sopMapper.restoreById(sopId);
    }

    /**
     * 回收站彻底删除（仅 SOP 创建者）：清理关联记录后从数据库中移除
     */
    @Override
    @Transactional
    public void purgeFromRecycleBin(Long userId, Long sopId) {
        Sop sop = sopMapper.selectDeletedById(sopId);
        if (sop == null) throw new NotFoundException("回收站中不存在该 SOP");
        if (!userId.equals(sop.getUserId()) && !sopAccessService.canEdit(sop, userId)) {
            throw new ForbiddenException("无权删除该 SOP");
        }
        // 清理关联记录（执行记录在软删除时已清理，这里兜底）
        List<Long> executionIds = executionMapper.selectList(
                new LambdaQueryWrapper<SopExecution>().eq(SopExecution::getSopId, sopId)
        ).stream().map(SopExecution::getId).collect(java.util.stream.Collectors.toList());
        if (!executionIds.isEmpty()) {
            stepRecordMapper.delete(
                    new LambdaQueryWrapper<ExecutionStepRecord>().in(ExecutionStepRecord::getExecutionId, executionIds));
            exceptionMapper.delete(
                    new LambdaQueryWrapper<SopException>().in(SopException::getExecutionId, executionIds));
        }
        executionMapper.delete(new LambdaQueryWrapper<SopExecution>().eq(SopExecution::getSopId, sopId));
        executionStatMapper.delete(new LambdaQueryWrapper<ExecutionStat>().eq(ExecutionStat::getSopId, sopId));
        versionMapper.delete(new LambdaQueryWrapper<SopVersion>().eq(SopVersion::getSopId, sopId));
        scheduleTaskMapper.delete(new LambdaQueryWrapper<ScheduleTask>().eq(ScheduleTask::getSopId, sopId));
        draftMapper.delete(new LambdaQueryWrapper<SopDraft>().eq(SopDraft::getSopId, sopId));
        sopIndexingService.unindexSop(sopId);

        // 彻底删除（绕过软删除标记）
        sopMapper.purgeById(sopId);
    }

    @Override
    @Transactional
    public void transferToOrganization(Long id, Long userId, Long orgId) {
        Sop sop = sopMapper.selectById(id);
        if (sop == null) throw new RuntimeException("SOP不存在");
        if (sop.getOrgId() != null) throw new RuntimeException("该 SOP 已经属于一个组织");
        if (!sop.getUserId().equals(userId)) throw new RuntimeException("仅所有者可转移 SOP");
        
        if (!organizationService.isMember(userId, orgId)) {
            throw new RuntimeException("您不是该组织的成员");
        }

        sop.setOrgId(orgId);
        // 转移后状态改为草稿，需重新通过组织的审核流程
        sop.setStatus("draft");
        sop.setUpdatedAt(LocalDateTime.now());
        sopMapper.updateById(sop);
    }

    private void createVersionSnapshot(Sop sop, Long userId, String summary) {
        versionMapper.update(null, new LambdaUpdateWrapper<SopVersion>()
                .eq(SopVersion::getSopId, sop.getId())
                .set(SopVersion::getIsCurrent, 0));

        SopVersion nv = new SopVersion();
        nv.setSopId(sop.getId());
        nv.setVersion(sop.getVersion());
        nv.setChangeSummary(summary);
        String content = sop.getContent();
        if (content != null && content.length() > 60_000) {
            throw new RuntimeException("SOP内容过大，请精简后重试");
        }
        nv.setContent(content);
        nv.setIsCurrent(1);
        nv.setCreatorId(userId);
        nv.setCreatedAt(LocalDateTime.now());
        versionMapper.insert(nv);
    }

    /** 单个 SOP 最多步骤数 */
    private static final int MAX_STEPS = 200;
    /** 步骤检查项上限 */
    private static final int MAX_CHECK_ITEMS = 20;

    /**
     * 校验步骤内容的结构（4.4 服务端校验）：
     * 步骤 1-{MAX_STEPS} 个、标题必填且不超过 100 字、时长 >= 0、检查项不超过 {MAX_CHECK_ITEMS} 个且必须有内容
     */
    private void validateContent(List<com.biaofan.dto.SopRequest.StepItem> content) {
        if (content == null || content.isEmpty()) {
            throw new RuntimeException("SOP 至少需要一个步骤");
        }
        if (content.size() > MAX_STEPS) {
            throw new RuntimeException("步骤数量不能超过 " + MAX_STEPS);
        }
        for (int i = 0; i < content.size(); i++) {
            com.biaofan.dto.SopRequest.StepItem step = content.get(i);
            if (step.getTitle() == null || step.getTitle().isBlank()) {
                throw new RuntimeException("第 " + (i + 1) + " 个步骤缺少标题");
            }
            if (step.getTitle().length() > 100) {
                throw new RuntimeException("第 " + (i + 1) + " 个步骤标题过长（最多 100 字）");
            }
            if (step.getDuration() != null && step.getDuration() < 0) {
                throw new RuntimeException("第 " + (i + 1) + " 个步骤时长不能为负数");
            }
            List<?> checks = step.getCheckItems();
            if (checks != null && checks.size() > MAX_CHECK_ITEMS) {
                throw new RuntimeException("第 " + (i + 1) + " 个步骤的检查项不能超过 " + MAX_CHECK_ITEMS + " 个");
            }
            if (checks != null) {
                for (Object check : checks) {
                    if (check == null) {
                        throw new RuntimeException("第 " + (i + 1) + " 个步骤存在空的检查项");
                    }
                    if (check instanceof String s && s.isBlank()) {
                        throw new RuntimeException("第 " + (i + 1) + " 个步骤存在空的检查项");
                    }
                    if (check instanceof java.util.Map<?, ?> map) {
                        Object label = map.get("label");
                        if (label == null || label.toString().isBlank()) {
                            throw new RuntimeException("第 " + (i + 1) + " 个步骤存在没有名称的检查项");
                        }
                    }
                }
            }
        }
    }

    private void validatePeriod(String period) {
        if (period != null && !PERIODS.contains(period)) {
            throw new RuntimeException("执行周期无效");
        }
    }

    private void validateShareScope(String shareScope) {
        if (shareScope != null && !SHARE_SCOPES.contains(shareScope)) {
            throw new RuntimeException("共享范围无效");
        }
    }

    private void fillSop(Sop sop, SopRequest req) {
        validatePeriod(req.getPeriod());
        sop.setTitle(req.getTitle());
        sop.setDescription(req.getDescription());
        sop.setCategory(req.getCategory() != null ? req.getCategory() : "daily");
        // 执行周期驱动周期实例生成；未传时保持原值，新建默认 none
        sop.setPeriod(req.getPeriod() != null ? req.getPeriod() : (sop.getPeriod() != null ? sop.getPeriod() : "none"));
        sop.setShareScope(req.getShareScope() != null ? req.getShareScope() : "private");
        try {
            sop.setContent(objectMapper.writeValueAsString(req.getContent()));
            sop.setTags(objectMapper.writeValueAsString(req.getTags()));
        } catch (JsonProcessingException e) {
            throw new RuntimeException("序列化失败");
        }
    }
}
