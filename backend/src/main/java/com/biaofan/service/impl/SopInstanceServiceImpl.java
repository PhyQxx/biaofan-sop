package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.entity.*;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.mapper.*;
import com.biaofan.service.GamificationService;
import com.biaofan.service.NotificationService;
import com.biaofan.service.SopInstanceService;
import com.biaofan.service.SopVersionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * SOP实例服务实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SopInstanceServiceImpl implements SopInstanceService {

    private final SopInstanceMapper instanceMapper;
    private final SopMapper sopMapper;
    private final SopExecutionMapper executionMapper;
    private final ExecutionStepRecordMapper stepRecordMapper;
    private final NotificationService notificationService;
    private final GamificationService gamificationService;
    private final ObjectMapper objectMapper;
    private final SopVersionService versionService;

    /** 逾期任务补做时顺延的期限（天） */
    private static final int RESUME_GRACE_DAYS = 3;

    @Override
    public Page<SopInstance> getMyInstances(Long userId, String status, int page, int pageSize) {
        if (pageSize > 100) pageSize = 100;
        if (page < 1) page = 1;
        LambdaQueryWrapper<SopInstance> q = new LambdaQueryWrapper<SopInstance>()
                .eq(SopInstance::getExecutorId, userId)
                .orderByDesc(SopInstance::getCreatedAt);
        if (status != null && !status.isEmpty()) {
            q.eq(SopInstance::getStatus, status);
        }
        Page<SopInstance> p = new Page<>(page, pageSize);
        Page<SopInstance> result = instanceMapper.selectPage(p, q);
        fillSopInfo(result.getRecords());
        return result;
    }

    /**
     * 批量填充列表展示字段（SOP 标题 / 业务分类 / 步骤数），消除前端 N+1（4.1）
     */
    private void fillSopInfo(List<SopInstance> records) {
        if (records == null || records.isEmpty()) return;
        Set<Long> sopIds = records.stream()
                .map(SopInstance::getSopId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (sopIds.isEmpty()) return;
        Map<Long, Sop> sopMap = sopMapper.selectBatchIds(sopIds).stream()
                .collect(Collectors.toMap(Sop::getId, s -> s));
        for (SopInstance inst : records) {
            Sop sop = sopMap.get(inst.getSopId());
            if (sop == null) continue;
            inst.setSopTitle(sop.getTitle());
            inst.setSopCategory(sop.getCategory());
            List<?> steps = parseJson(sop.getContent(), List.class);
            inst.setStepCount(steps != null ? steps.size() : 0);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public SopInstance getInstance(Long instanceId) {
        SopInstance inst = instanceMapper.selectById(instanceId);
        if (inst == null) throw new RuntimeException("实例不存在");
        return inst;
    }

    @Override
    public Sop getSopByInstanceId(Long instanceId) {
        SopInstance inst = getInstance(instanceId);
        // 内容取实例生成时固化的版本，SOP 之后被修改不影响待执行的实例
        return versionService.getSopAtVersion(inst.getSopId(), inst.getSopVersion());
    }

    @Override
    public SopExecution getLinkedExecution(Long userId, Long instanceId) {
        return linkedExecution(getInstance(instanceId));
    }

    /**
     * 实例对应的执行单：优先按 instance_id 关联查找；
     * 关联字段上线之前激活的实例没有关联，回退为"该执行人对同一 SOP 最近的一条执行单"
     */
    private SopExecution linkedExecution(SopInstance inst) {
        SopExecution linked = executionMapper.selectOne(
                new LambdaQueryWrapper<SopExecution>()
                        .eq(SopExecution::getInstanceId, inst.getId())
                        .last("LIMIT 1"));
        if (linked != null) return linked;
        return executionMapper.selectOne(
                new LambdaQueryWrapper<SopExecution>()
                        .eq(SopExecution::getExecutorId, inst.getExecutorId())
                        .eq(SopExecution::getSopId, inst.getSopId())
                        .orderByDesc(SopExecution::getCreatedAt)
                        .last("LIMIT 1"));
    }

    /**
     * 逾期后补做：把逾期的实例恢复为可执行状态，并顺延一段补做期限
     */
    @Override
    @Transactional
    public void resumeInstance(Long userId, Long instanceId) {
        SopInstance inst = getInstance(instanceId);
        if (!inst.getExecutorId().equals(userId)) throw new ForbiddenException("无权操作");
        if (!"overdue".equals(inst.getStatus())) {
            throw new RuntimeException("只有已逾期的任务可以补做");
        }
        SopExecution linked = linkedExecution(inst);
        LocalDateTime graceDeadline = LocalDateTime.now().plusDays(RESUME_GRACE_DAYS);

        // 逾期检测按 periodEnd 判断，补做需要顺延它
        inst.setPeriodEnd(graceDeadline);
        // 已激活过的实例直接回到进行中；尚未激活的回到待执行，由执行页激活
        inst.setStatus(linked == null ? "pending" : "in_progress");
        inst.setUpdatedAt(LocalDateTime.now());
        instanceMapper.updateById(inst);

        if (linked != null) {
            linked.setStatus("in_progress");
            linked.setDeadline(graceDeadline);
            linked.setUpdatedAt(LocalDateTime.now());
            executionMapper.updateById(linked);
        }

        Sop sop = sopMapper.selectById(inst.getSopId());
        notificationService.createAndDispatch(userId, "execution_resumed", "任务已恢复执行",
                "逾期的任务《" + (sop != null ? sop.getTitle() : "") + "》已恢复，请在 " + graceDeadline.toLocalDate() + " 前完成。",
                "instance", inst.getId());
    }

    @Override
    @Transactional
    public void activateInstance(Long userId, Long instanceId) {
        SopInstance inst = getInstance(instanceId);
        if (!inst.getExecutorId().equals(userId)) throw new RuntimeException("无权操作");
        if (!"pending".equals(inst.getStatus())) return;

        inst.setStatus("in_progress");
        inst.setCurrentStep(1);
        inst.setStartedAt(LocalDateTime.now());
        inst.setUpdatedAt(LocalDateTime.now());
        instanceMapper.updateById(inst);

        SopExecution exec = new SopExecution();
        exec.setInstanceId(instanceId); // 与实例建立关联
        exec.setOrgId(inst.getOrgId()); // Set OrgId
        exec.setSopId(inst.getSopId());
        exec.setSopVersion(inst.getSopVersion());
        exec.setExecutorId(userId);
        exec.setStatus("in_progress");
        exec.setCurrentStep(1);
        // 执行单的截止时间取实例的周期结束时间，用于逾期检测
        exec.setDeadline(inst.getPeriodEnd());
        exec.setStartedAt(LocalDateTime.now());
        exec.setCreatedAt(LocalDateTime.now());
        exec.setUpdatedAt(LocalDateTime.now());
        executionMapper.insert(exec);

        Sop sop = sopMapper.selectById(inst.getSopId());
        notificationService.createAndDispatch(
                userId,
                "execution_started",
                "SOP 开始执行",
                "您已开始执行 SOP《" + (sop != null ? sop.getTitle() : "") + "》",
                "sop",
                inst.getSopId());
    }

    @Override
    @Transactional
    public boolean completeStep(Long userId, Long instanceId, int stepIndex, String notes,
                                 Map<String, Object> checkData, String guidance, String imageUrl) {
        SopInstance inst = getInstance(instanceId);
        if (!inst.getExecutorId().equals(userId)) throw new ForbiddenException("无权操作");
        if (!"in_progress".equals(inst.getStatus())) throw new RuntimeException("实例状态不允许操作");

        Sop sop = sopMapper.selectById(inst.getSopId());
        if (sop == null) throw new RuntimeException("SOP已删除");
        List<?> steps = parseJson(versionService.resolveContent(inst.getSopId(), inst.getSopVersion()), List.class);
        if (steps == null) steps = Collections.emptyList();
        if (stepIndex < 1 || stepIndex > steps.size()) throw new RuntimeException("步骤序号无效: " + stepIndex);

        SopExecution latestExec = linkedExecution(inst);
        if (latestExec == null) throw new RuntimeException("无执行记录");
        if ("overdue".equals(latestExec.getStatus())) {
            throw new RuntimeException("任务已逾期，不能继续打卡，可以先申请补做");
        }
        if ("completed".equals(latestExec.getStatus()) || "cancelled".equals(latestExec.getStatus())) {
            throw new RuntimeException("任务已结束，不能再打卡");
        }
        
        ExecutionStepRecord existing = stepRecordMapper.selectOne(
            new LambdaQueryWrapper<ExecutionStepRecord>()
                .eq(ExecutionStepRecord::getExecutionId, latestExec.getId())
                .eq(ExecutionStepRecord::getStepIndex, stepIndex)
        );
        // 同一步骤重复提交视为成功
        if (existing != null) return stepIndex >= steps.size();

        // 步骤须按顺序完成：进行中的实例 currentStep 即下一个待完成的步骤
        int expectedStep = inst.getCurrentStep() == null || inst.getCurrentStep() < 1 ? 1 : inst.getCurrentStep();
        if (stepIndex != expectedStep) throw new RuntimeException("请按顺序完成步骤");

        ExecutionStepRecord record = new ExecutionStepRecord();
        record.setExecutionId(latestExec.getId());
        record.setStepIndex(stepIndex);
        Object stepObj = steps.get(stepIndex - 1);
        if (stepObj instanceof Map) {
            record.setStepTitle((String) ((Map<?, ?>) stepObj).get("title"));
        }
        record.setCompletedAt(LocalDateTime.now());
        record.setNotes(notes);
        record.setGuidance(guidance);
        record.setImageUrl(imageUrl);
        if (checkData != null) {
            try { record.setCheckData(objectMapper.writeValueAsString(checkData)); } catch (Exception e) { record.setCheckData("{}"); }
        }
        stepRecordMapper.insert(record);

        boolean completed = stepIndex >= steps.size();
        if (completed) {
            inst.setStatus("completed");
            inst.setCompletedAt(LocalDateTime.now());
            inst.setCurrentStep(stepIndex);
            latestExec.setStatus("completed");
            latestExec.setCompletedAt(LocalDateTime.now());
            latestExec.setCurrentStep(stepIndex);
            latestExec.setUpdatedAt(LocalDateTime.now());
            executionMapper.updateById(latestExec);
            
            notificationService.createAndDispatch(userId, "execution_completed", "SOP 执行完成",
                    "您执行的 SOP《" + (sop != null ? sop.getTitle() : "已删除SOP") + "》已全部完成！", "sop", sop.getId());
            
            // Trigger gamification on last step
            gamificationService.onExecutionCompleted(userId, inst.getOrgId(), inst.getSopId());
        } else {
            inst.setCurrentStep(stepIndex + 1);
            latestExec.setCurrentStep(stepIndex + 1);
            latestExec.setUpdatedAt(LocalDateTime.now());
            executionMapper.updateById(latestExec);
        }
        inst.setUpdatedAt(LocalDateTime.now());
        instanceMapper.updateById(inst);
        return completed;
    }

    /**
     * 结束实例
     * 步骤已全部完成时按正常完成处理并发放奖励；仍有未完成步骤时视为提前终止（cancelled），不计完成、不发放奖励。
     * 已结束的实例重复调用不产生任何变更。
     */
    @Override
    @Transactional
    public void finishInstance(Long userId, Long instanceId) {
        SopInstance inst = getInstance(instanceId);
        if (!inst.getExecutorId().equals(userId)) throw new ForbiddenException("无权操作");
        if ("completed".equals(inst.getStatus()) || "cancelled".equals(inst.getStatus())) return;

        Sop sop = sopMapper.selectById(inst.getSopId());
        List<?> steps = sop != null ? parseJson(versionService.resolveContent(inst.getSopId(), inst.getSopVersion()), List.class) : null;
        int totalSteps = steps != null ? steps.size() : 0;
        SopExecution latestExec = linkedExecution(inst);
        Long doneSteps = latestExec == null ? 0L : stepRecordMapper.selectCount(
                new LambdaQueryWrapper<ExecutionStepRecord>().eq(ExecutionStepRecord::getExecutionId, latestExec.getId()));
        boolean allStepsDone = totalSteps > 0 && doneSteps != null && doneSteps >= totalSteps;

        LocalDateTime now = LocalDateTime.now();
        String sopTitle = sop != null ? sop.getTitle() : "已删除SOP";
        if (allStepsDone) {
            inst.setStatus("completed");
            notificationService.createAndDispatch(userId, "execution_completed", "SOP 执行完成",
                    "您执行的 SOP《" + sopTitle + "》已全部完成！", "sop", inst.getSopId());
            gamificationService.onExecutionCompleted(userId, inst.getOrgId(), inst.getSopId());
        } else {
            inst.setStatus("cancelled");
            notificationService.createAndDispatch(userId, "execution_cancelled", "SOP 执行已终止",
                    "SOP《" + sopTitle + "》在步骤未全部完成的情况下被终止。", "sop", inst.getSopId());
        }
        inst.setCompletedAt(now);
        inst.setUpdatedAt(now);
        instanceMapper.updateById(inst);

        // 关联的执行单同步结束状态
        if (latestExec != null && !"completed".equals(latestExec.getStatus())) {
            latestExec.setStatus(inst.getStatus());
            latestExec.setCompletedAt(now);
            latestExec.setUpdatedAt(now);
            executionMapper.updateById(latestExec);
        }
    }

    @Override
    @Transactional
    public int undoLastStep(Long userId, Long instanceId) {
        SopInstance inst = getInstance(instanceId);
        if (!inst.getExecutorId().equals(userId)) throw new ForbiddenException("无权操作");
        if (!"in_progress".equals(inst.getStatus())) throw new RuntimeException("当前状态不允许撤销");
        // 尚无已完成的步骤
        if (inst.getCurrentStep() == null || inst.getCurrentStep() <= 1) return 0;

        SopExecution latestExec = linkedExecution(inst);
        if (latestExec == null) return 0;

        ExecutionStepRecord lastRecord = stepRecordMapper.selectOne(
            new LambdaQueryWrapper<ExecutionStepRecord>()
                .eq(ExecutionStepRecord::getExecutionId, latestExec.getId())
                .orderByDesc(ExecutionStepRecord::getStepIndex)
                .last("LIMIT 1")
        );
        if (lastRecord == null) return 0;

        int undoneStepIndex = lastRecord.getStepIndex();
        stepRecordMapper.deleteById(lastRecord.getId());
        // 被撤销的步骤重新成为当前步骤
        inst.setCurrentStep(undoneStepIndex);
        inst.setUpdatedAt(LocalDateTime.now());
        instanceMapper.updateById(inst);

        latestExec.setCurrentStep(undoneStepIndex);
        latestExec.setUpdatedAt(LocalDateTime.now());
        executionMapper.updateById(latestExec);

        return undoneStepIndex;
    }

    @Override
    @Transactional
    public void generatePeriodicInstances() {
        LocalDate today = LocalDate.now();
        List<Sop> publishedSops = sopMapper.selectList(
                new LambdaQueryWrapper<Sop>()
                        .eq(Sop::getStatus, "published")
                        // 执行周期驱动周期实例生成（4.3 拆分后 category 为业务分类）
                        .in(Sop::getPeriod, "daily", "weekly", "monthly", "yearly"));

        for (Sop sop : publishedSops) {
            generateForSop(sop, today);
        }
    }

    private void generateForSop(Sop sop, LocalDate date) {
        String category = sop.getPeriod() != null ? sop.getPeriod() : sop.getCategory();
        LocalDateTime periodStart;
        LocalDateTime periodEnd;

        switch (category) {
            case "daily": periodStart = date.atStartOfDay(); periodEnd = date.atTime(23, 59, 59); break;
            case "weekly": periodStart = date.with(DayOfWeek.MONDAY).atStartOfDay(); periodEnd = date.with(DayOfWeek.SUNDAY).atTime(23, 59, 59); break;
            case "monthly": periodStart = date.withDayOfMonth(1).atStartOfDay(); periodEnd = date.with(TemporalAdjusters.lastDayOfMonth()).atTime(23, 59, 59); break;
            case "yearly": periodStart = date.withDayOfYear(1).atStartOfDay(); periodEnd = date.with(TemporalAdjusters.lastDayOfYear()).atTime(23, 59, 59); break;
            default: return;
        }

        SopInstance inst = new SopInstance();
        inst.setOrgId(sop.getOrgId()); // Copy OrgId from SOP
        inst.setSopId(sop.getId());
        inst.setSopVersion(sop.getVersion() != null ? sop.getVersion() : 1);
        inst.setExecutorId(sop.getUserId());
        inst.setPeriodStart(periodStart);
        inst.setPeriodEnd(periodEnd);
        inst.setStatus("pending");
        inst.setCurrentStep(0);
        inst.setCreatedAt(LocalDateTime.now());
        inst.setUpdatedAt(LocalDateTime.now());
        
        if (instanceMapper.insertIgnore(inst) == 0) return;

        notificationService.createAndDispatch(sop.getUserId(), "schedule_triggered", "SOP 待执行提醒",
                "您的 " + categoryLabel(category) + " SOP《" + sop.getTitle() + "》已生成，请在 " + periodEnd.toLocalDate() + " 前完成。",
                "sop", sop.getId());
    }

    @Override
    @Transactional
    public void markOverdueInstances() {
        List<SopInstance> overdue = instanceMapper.selectList(
                new LambdaQueryWrapper<SopInstance>()
                        .in(SopInstance::getStatus, "pending", "in_progress")
                        .lt(SopInstance::getPeriodEnd, LocalDateTime.now()));

        for (SopInstance inst : overdue) {
            inst.setStatus("overdue");
            inst.setUpdatedAt(LocalDateTime.now());
            instanceMapper.updateById(inst);

            Sop sop = sopMapper.selectById(inst.getSopId());
            notificationService.createAndDispatch(inst.getExecutorId(), "execution_overdue", "SOP 执行逾期",
                    "SOP《" + (sop != null ? sop.getTitle() : "（已删除）") + "》已超过执行期限", "sop", inst.getSopId());
        }
    }

    private String categoryLabel(String category) {
        return switch (category) { case "daily" -> "日"; case "weekly" -> "周"; case "monthly" -> "月"; case "yearly" -> "年"; default -> ""; };
    }

    private <T> T parseJson(String json, Class<T> clazz) {
        if (json == null || json.isBlank()) return null;
        try { return objectMapper.readValue(json, clazz); } catch (Exception e) { return null; }
    }
}
