package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.entity.*;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.exception.NotFoundException;
import com.biaofan.mapper.*;
import com.biaofan.service.GamificationService;
import com.biaofan.service.NotificationService;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.SopExecutionService;
import com.biaofan.service.StepImageVerificationService;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.SopVersionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * SOP执行服务实现类
 */
@Slf4j
@Service
public class SopExecutionServiceImpl implements SopExecutionService {

    @Autowired
    private StringRedisTemplate redisTemplate;

    private final SopExecutionMapper executionMapper;
    private final SopMapper sopMapper;
    private final ExecutionStepRecordMapper stepRecordMapper;
    private final NotificationService notificationService;
    private final GamificationService gamificationService;
    private final ObjectMapper objectMapper;
    private final SopAccessService sopAccessService;
    private final SopVersionService versionService;
    private final StepImageVerificationService stepImageVerificationService;
    private final com.biaofan.service.OrganizationService organizationService;

    public SopExecutionServiceImpl(
            SopExecutionMapper executionMapper,
            SopMapper sopMapper,
            ExecutionStepRecordMapper stepRecordMapper,
            NotificationService notificationService,
            GamificationService gamificationService,
            ObjectMapper objectMapper,
            SopAccessService sopAccessService,
            SopVersionService versionService,
            StepImageVerificationService stepImageVerificationService,
            com.biaofan.service.OrganizationService organizationService) {
        this.executionMapper = executionMapper;
        this.sopMapper = sopMapper;
        this.stepRecordMapper = stepRecordMapper;
        this.notificationService = notificationService;
        this.gamificationService = gamificationService;
        this.objectMapper = objectMapper;
        this.sopAccessService = sopAccessService;
        this.versionService = versionService;
        this.stepImageVerificationService = stepImageVerificationService;
        this.organizationService = organizationService;
    }

    @Override
    @Transactional
    public SopExecution startExecution(Long userId, Long sopId) {
        String idempotencyKey = "exec_start:" + userId + ":" + sopId;
        Boolean started = redisTemplate.opsForValue().setIfAbsent(idempotencyKey, "1", Duration.ofSeconds(5));
        if (Boolean.FALSE.equals(started)) {
            SopExecution existing = executionMapper.selectOne(
                new LambdaQueryWrapper<SopExecution>()
                    .eq(SopExecution::getExecutorId, userId)
                    .eq(SopExecution::getSopId, sopId)
                    .in(SopExecution::getStatus, "pending", "in_progress")
            );
            if (existing != null) return existing;
        }

        Sop sop = sopMapper.selectById(sopId);
        if (sop == null) throw new NotFoundException("SOP不存在");
        // 仅 SOP 可见者可执行：个人 SOP 限本人，组织 SOP 限成员
        if (!sopAccessService.canView(sop, userId)) throw new ForbiddenException("无权执行该SOP");
        if (!"published".equals(sop.getStatus())) throw new RuntimeException("SOP未发布");

        SopExecution ongoing = executionMapper.selectOne(
            new LambdaQueryWrapper<SopExecution>()
                .eq(SopExecution::getExecutorId, userId)
                .eq(SopExecution::getSopId, sopId)
                .in(SopExecution::getStatus, "pending", "in_progress")
        );
        if (ongoing != null) return ongoing;

        SopExecution e = new SopExecution();
        e.setOrgId(sop.getOrgId()); // Copy OrgId from SOP
        e.setSopId(sopId);
        e.setSopVersion(sop.getVersion());
        e.setExecutorId(userId);
        e.setStatus("pending");
        e.setCurrentStep(0);
        e.setStartedAt(LocalDateTime.now());
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(LocalDateTime.now());
        executionMapper.insert(e);

        notificationService.createAndDispatch(userId, "execution_started",
                "SOP 开始执行", "您已开始执行 SOP《" + sop.getTitle() + "》，记得完成所有步骤哦！", "sop", sop.getId());

        return e;
    }

    @Override
    @Transactional
    public boolean completeStep(Long userId, Long executionId, int stepIndex, String notes,
                                 Map<String, Object> checkData, String guidance, String imageUrl) {
        SopExecution exec = getExecution(executionId);
        if (!exec.getExecutorId().equals(userId)) throw new ForbiddenException("无权操作");
        if (!"in_progress".equals(exec.getStatus())) throw new RuntimeException("执行状态不允许操作");

        Sop sop = sopMapper.selectById(exec.getSopId());
        if (sop == null) throw new NotFoundException("SOP已删除");
        // 步骤以开始执行时固化的版本为准，SOP 之后被修改不影响进行中的执行
        List<?> steps = parseJson(versionService.resolveContent(exec.getSopId(), exec.getSopVersion()), List.class);
        if (steps == null) steps = Collections.emptyList();
        if (stepIndex < 1 || stepIndex > steps.size()) throw new RuntimeException("步骤序号无效: " + stepIndex);

        ExecutionStepRecord existing = stepRecordMapper.selectOne(
            new LambdaQueryWrapper<ExecutionStepRecord>()
                .eq(ExecutionStepRecord::getExecutionId, executionId)
                .eq(ExecutionStepRecord::getStepIndex, stepIndex)
        );
        // 同一步骤重复提交视为成功
        if (existing != null) return stepIndex >= steps.size();

        // 步骤须按顺序完成：进行中的执行单 currentStep 即下一个待完成的步骤
        int expectedStep = exec.getCurrentStep() == null || exec.getCurrentStep() < 1 ? 1 : exec.getCurrentStep();
        if (stepIndex != expectedStep) throw new RuntimeException("请按顺序完成步骤");

        ExecutionStepRecord record = new ExecutionStepRecord();
        record.setExecutionId(executionId);
        record.setStepIndex(stepIndex);
        Map<?, ?> step = (Map<?, ?>) steps.get(stepIndex - 1);
        record.setStepTitle((String) step.get("title"));
        
        // 查找上一步完成时间作为当前步开始时间
        if (stepIndex == 1) {
            record.setStartedAt(exec.getStartedAt());
        } else {
            ExecutionStepRecord prev = stepRecordMapper.selectOne(
                new LambdaQueryWrapper<ExecutionStepRecord>()
                    .eq(ExecutionStepRecord::getExecutionId, executionId)
                    .eq(ExecutionStepRecord::getStepIndex, stepIndex - 1)
            );
            record.setStartedAt(prev != null ? prev.getCompletedAt() : exec.getStartedAt());
        }
        
        record.setCompletedAt(LocalDateTime.now());
        record.setNotes(notes);
        record.setGuidance(guidance);
        record.setImageUrl(imageUrl);
        if (checkData != null) {
            try { record.setCheckData(objectMapper.writeValueAsString(checkData)); } catch (Exception ex) { record.setCheckData("{}"); }
        }
        stepRecordMapper.insert(record);

        // 有照片时触发 AI 验证：放到事务提交之后异步执行，避免在大模型调用期间一直占用事务
        if (imageUrl != null && !imageUrl.isBlank()) {
            Long recordId = record.getId();
            Runnable verify = () -> stepImageVerificationService.verifyAsync(userId, recordId);
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        verify.run();
                    }
                });
            } else {
                verify.run();
            }
        }

        boolean completed = stepIndex >= steps.size();
        if (completed) {
            exec.setStatus("completed");
            exec.setCompletedAt(LocalDateTime.now());
            exec.setCurrentStep(stepIndex);
            notificationService.createAndDispatch(userId, "execution_completed",
                    "SOP 执行完成", "您执行的 SOP《" + sop.getTitle() + "》已全部完成，干得漂亮！", "sop", sop.getId());
            
            // Pass OrgId to gamification
            gamificationService.onExecutionCompleted(userId, exec.getOrgId(), exec.getSopId());
        } else {
            // 单步完成不再发通知：几十步的 SOP 会刷出几十条，只保留开始与完成两个节点
            exec.setCurrentStep(stepIndex + 1);
        }
        exec.setUpdatedAt(LocalDateTime.now());
        executionMapper.updateById(exec);
        return completed;
    }

    @Override
    @Transactional
    public void activateExecution(Long userId, Long executionId) {
        SopExecution exec = getExecution(executionId);
        if (!exec.getExecutorId().equals(userId)) throw new ForbiddenException("无权操作");
        if (!"pending".equals(exec.getStatus())) return;
        exec.setStatus("in_progress");
        exec.setCurrentStep(1);
        exec.setStartedAt(LocalDateTime.now());
        exec.setUpdatedAt(LocalDateTime.now());
        executionMapper.updateById(exec);
    }

    /**
     * 结束执行
     * 步骤已全部完成时按正常完成处理并发放奖励；仍有未完成步骤时视为提前终止（cancelled），不计完成、不发放奖励。
     * 已结束的执行单重复调用不产生任何变更。
     */
    @Override
    @Transactional
    public void finishExecution(Long userId, Long executionId) {
        SopExecution exec = getExecution(executionId);
        if (!exec.getExecutorId().equals(userId)) throw new ForbiddenException("无权操作");
        if ("completed".equals(exec.getStatus()) || "cancelled".equals(exec.getStatus())) return;

        Sop sop = sopMapper.selectById(exec.getSopId());
        String content = versionService.resolveContent(exec.getSopId(), exec.getSopVersion());
        List<?> steps = parseJson(content, List.class);
        int totalSteps = steps != null ? steps.size() : 0;
        Long doneSteps = stepRecordMapper.selectCount(
                new LambdaQueryWrapper<ExecutionStepRecord>().eq(ExecutionStepRecord::getExecutionId, executionId));
        boolean allStepsDone = totalSteps > 0 && doneSteps != null && doneSteps >= totalSteps;

        LocalDateTime now = LocalDateTime.now();
        String sopTitle = sop != null ? sop.getTitle() : "";
        if (allStepsDone) {
            exec.setStatus("completed");
            exec.setCompletedAt(now);
            notificationService.createAndDispatch(userId, "execution_completed",
                    "SOP 执行完成", "您执行的 SOP《" + sopTitle + "》已全部完成！", "sop", exec.getSopId());
            gamificationService.onExecutionCompleted(userId, exec.getOrgId(), exec.getSopId());
        } else {
            exec.setStatus("cancelled");
            notificationService.createAndDispatch(userId, "execution_cancelled",
                    "SOP 执行已终止", "SOP《" + sopTitle + "》在步骤未全部完成的情况下被终止。", "sop", exec.getSopId());
        }
        exec.setUpdatedAt(now);
        executionMapper.updateById(exec);
    }

    @Override
    @Transactional
    public int undoLastStep(Long userId, Long executionId) {
        SopExecution exec = getExecution(executionId);
        if (!exec.getExecutorId().equals(userId)) throw new ForbiddenException("无权操作");
        if (!"in_progress".equals(exec.getStatus())) throw new RuntimeException("当前状态不允许撤销");
        // 尚无已完成的步骤
        if (exec.getCurrentStep() == null || exec.getCurrentStep() <= 1) return 0;

        ExecutionStepRecord lastRecord = stepRecordMapper.selectOne(
            new LambdaQueryWrapper<ExecutionStepRecord>()
                .eq(ExecutionStepRecord::getExecutionId, executionId)
                .orderByDesc(ExecutionStepRecord::getStepIndex)
                .last("LIMIT 1")
        );
        if (lastRecord == null) return 0;

        int undoneStepIndex = lastRecord.getStepIndex();
        stepRecordMapper.deleteById(lastRecord.getId());
        // 被撤销的步骤重新成为当前步骤
        exec.setCurrentStep(undoneStepIndex);
        exec.setUpdatedAt(LocalDateTime.now());
        executionMapper.updateById(exec);
        return undoneStepIndex;
    }

    /**
     * 把已过截止时间、仍未完成的执行单标记为逾期，并通知执行人
     */
    @Override
    @Transactional
    public void markOverdue() {
        List<SopExecution> overdue = executionMapper.selectList(
                new LambdaQueryWrapper<SopExecution>()
                        .in(SopExecution::getStatus, "pending", "in_progress")
                        .isNotNull(SopExecution::getDeadline)
                        .lt(SopExecution::getDeadline, LocalDateTime.now()));
        for (SopExecution exec : overdue) {
            exec.setStatus("overdue");
            exec.setUpdatedAt(LocalDateTime.now());
            executionMapper.updateById(exec);
            Sop sop = sopMapper.selectById(exec.getSopId());
            String title = sop != null ? sop.getTitle() : "";
            notificationService.createAndDispatch(exec.getExecutorId(), "execution_overdue", "任务已逾期",
                    "SOP《" + title + "》已超过截止时间，请尽快处理。",
                    "execution", exec.getId());
            // 4.1 逾期上报：同步通知组织管理员（排除执行人自己）
            if (exec.getOrgId() != null) {
                java.util.Set<Long> managers = new java.util.LinkedHashSet<>(organizationService.listAdmins(exec.getOrgId()));
                managers.remove(exec.getExecutorId());
                for (Long managerId : managers) {
                    notificationService.createAndDispatch(managerId, "execution_overdue", "成员任务逾期",
                            "成员的 SOP《" + title + "》已逾期，请跟进处理。",
                            "execution", exec.getId());
                }
            }
        }
    }

    @Override
    public Page<SopExecution> getMyExecutions(Long userId, String status, int page, int pageSize) {
        if (pageSize > 100) pageSize = 100;
        if (page < 1) page = 1;
        LambdaQueryWrapper<SopExecution> q = new LambdaQueryWrapper<SopExecution>()
                .eq(SopExecution::getExecutorId, userId)
                .orderByDesc(SopExecution::getCreatedAt);
        if (status != null && !status.isEmpty()) q.eq(SopExecution::getStatus, status);
        Page<SopExecution> p = new Page<>(page, pageSize);
        Page<SopExecution> result = executionMapper.selectPage(p, q);
        fillSopInfo(result.getRecords());
        return result;
    }

    /**
     * 批量填充列表展示字段（SOP 标题 / 业务分类 / 步骤数），
     * 一次查询替代前端逐条请求 SOP 详情（4.1 消除 N+1）
     */
    private void fillSopInfo(List<SopExecution> records) {
        if (records == null || records.isEmpty()) return;
        Set<Long> sopIds = records.stream()
                .map(SopExecution::getSopId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (sopIds.isEmpty()) return;
        Map<Long, Sop> sopMap = sopMapper.selectBatchIds(sopIds).stream()
                .collect(Collectors.toMap(Sop::getId, s -> s));
        for (SopExecution exec : records) {
            Sop sop = sopMap.get(exec.getSopId());
            if (sop == null) continue;
            exec.setSopTitle(sop.getTitle());
            exec.setSopCategory(sop.getCategory());
            List<?> steps = parseJson(sop.getContent(), List.class);
            exec.setStepCount(steps != null ? steps.size() : 0);
        }
    }

    @Override
    public SopExecution getExecution(Long executionId) {
        SopExecution e = executionMapper.selectById(executionId);
        if (e == null) throw new NotFoundException("执行记录不存在");
        return e;
    }

    @Override
    public Sop getExecutionSop(Long executionId) {
        SopExecution exec = getExecution(executionId);
        // 执行页看到的步骤与打卡校验使用同一份固化版本
        return versionService.getSopAtVersion(exec.getSopId(), exec.getSopVersion());
    }

    @Override
    public List<ExecutionStepRecord> getStepRecords(Long executionId) {
        return stepRecordMapper.selectList(
            new LambdaQueryWrapper<ExecutionStepRecord>()
                .eq(ExecutionStepRecord::getExecutionId, executionId)
                .orderByAsc(ExecutionStepRecord::getStepIndex)
        );
    }

    @Override
    public int getStepCount(Long executionId) {
        SopExecution e = getExecution(executionId);
        List<?> steps = parseJson(versionService.resolveContent(e.getSopId(), e.getSopVersion()), List.class);
        return steps != null ? steps.size() : 0;
    }

    private <T> T parseJson(String json, Class<T> clazz) {
        if (json == null || json.isBlank()) return null;
        try { return objectMapper.readValue(json, clazz); } catch (Exception e) { return null; }
    }
}
