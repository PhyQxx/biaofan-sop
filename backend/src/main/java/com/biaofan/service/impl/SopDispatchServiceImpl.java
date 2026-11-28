package com.biaofan.service.impl;


/**
 * SOP 派发服务实现
 * - 根据 SOP ID 和执行人 ID 创建执行单（SopExecution），并记录派发人与执行单的关联
 * - 支持批量派发、设置截止时间
 * - 通知被指派人
 */
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.dto.DispatchView;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopDispatch;
import com.biaofan.entity.SopExecution;
import com.biaofan.entity.User;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.exception.NotFoundException;
import com.biaofan.mapper.SopDispatchMapper;
import com.biaofan.mapper.SopExecutionMapper;
import com.biaofan.mapper.SopMapper;
import com.biaofan.mapper.UserMapper;
import com.biaofan.service.NotificationService;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.SopDispatchService;
import com.biaofan.service.WebhookService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * SOP分发服务实现类
 * 负责将已发布的SOP模板批量分发给指定的用户（被指派人）
 * 分发时自动创建待执行的执行记录和分发记录，两者一一关联
 *
 * 派发规则：
 * - 只能派发组织内的 SOP；个人 SOP 需先转移至组织
 * - 派发人须为 SOP 创建者或所在组织的管理员
 * - 被指派人须为该组织成员
 *
 * @author biaofan
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SopDispatchServiceImpl implements SopDispatchService {

    private final SopDispatchMapper dispatchMapper;
    private final SopMapper sopMapper;
    private final SopExecutionMapper executionMapper;
    private final UserMapper userMapper;
    private final ObjectMapper objectMapper;
    private final SopAccessService sopAccessService;
    private final OrganizationService organizationService;
    private final NotificationService notificationService;
    private final WebhookService webhookService;

    /**
     * 批量分发SOP模板给指定用户
     * @param dispatcherId 分发人ID
     * @param templateIds SOP模板ID列表
     * @param assigneeIds 被指派人ID列表
     * @param deadline 截止时间（可为空，表示不限时）
     * @return 创建的分发记录列表
     */
    @Override
    @Transactional
    public List<SopDispatch> batchDispatch(Long dispatcherId, List<Long> templateIds, List<Long> assigneeIds,
                                           LocalDateTime deadline) {
        if (templateIds == null || templateIds.isEmpty()) {
            throw new RuntimeException("模板ID列表不能为空");
        }
        if (assigneeIds == null || assigneeIds.isEmpty()) {
            throw new RuntimeException("指派人ID列表不能为空");
        }
        if (deadline != null && !deadline.isAfter(LocalDateTime.now())) {
            throw new RuntimeException("截止时间必须晚于当前时间");
        }

        List<SopDispatch> results = new ArrayList<>();

        for (Long sopId : templateIds) {
            Sop sop = sopMapper.selectById(sopId);
            if (sop == null) throw new NotFoundException("SOP不存在: " + sopId);
            if (sop.getOrgId() == null) {
                throw new RuntimeException("个人 SOP 不能派发，请先转移至组织");
            }
            if (!sopAccessService.canEdit(sop, dispatcherId)) {
                throw new ForbiddenException("无权派发该SOP: " + sop.getTitle());
            }
            if (!"published".equals(sop.getStatus())) continue;

            // 被指派人必须都是该组织的成员
            for (Long assigneeId : assigneeIds) {
                if (!organizationService.isMember(assigneeId, sop.getOrgId())) {
                    throw new RuntimeException("指派人 " + assigneeId + " 不是该组织成员");
                }
            }

            for (Long assigneeId : assigneeIds) {
                // 已有待执行/执行中的同一 SOP，不重复创建
                Long ongoing = executionMapper.selectCount(
                        new LambdaQueryWrapper<SopExecution>()
                                .eq(SopExecution::getExecutorId, assigneeId)
                                .eq(SopExecution::getSopId, sopId)
                                .in(SopExecution::getStatus, "pending", "in_progress"));
                if (ongoing != null && ongoing > 0) {
                    log.info("跳过重复派发: sopId={}, assigneeId={}", sopId, assigneeId);
                    continue;
                }

                LocalDateTime now = LocalDateTime.now();
                // 创建执行记录
                SopExecution exec = new SopExecution();
                exec.setOrgId(sop.getOrgId());
                exec.setSopId(sopId);
                exec.setSopVersion(sop.getVersion());
                exec.setExecutorId(assigneeId);
                exec.setStatus("pending");
                exec.setCurrentStep(1);
                exec.setDeadline(deadline);
                exec.setCreatedAt(now);
                exec.setUpdatedAt(now);
                executionMapper.insert(exec);

                // 创建分发记录，并与执行单关联
                SopDispatch dispatch = new SopDispatch();
                dispatch.setTemplateId(sopId);
                dispatch.setDispatcherId(dispatcherId);
                dispatch.setStatus("distributed");
                dispatch.setDispatchedAt(now);
                dispatch.setCreatedAt(now);
                dispatch.setUpdatedAt(now);
                dispatch.setAssigneeId(assigneeId);
                dispatch.setExecutionId(exec.getId());
                try {
                    dispatch.setTemplateIds(objectMapper.writeValueAsString(List.of(sopId)));
                    dispatch.setAssigneeIds(objectMapper.writeValueAsString(List.of(assigneeId)));
                } catch (Exception e) { /* ignore */ }
                dispatchMapper.insert(dispatch);
                results.add(dispatch);

                // 通知被指派人
                String deadlineText = deadline != null ? "，请在 " + deadline.toLocalDate() + " 前完成" : "";
                notificationService.createAndDispatch(assigneeId, "execution_assigned",
                        "SOP 派发通知", "SOP《" + sop.getTitle() + "》已派发给您" + deadlineText + "。",
                        "execution", exec.getId());

                // 组织配置了 Webhook 时同步通知
                webhookService.sendNotification(sop.getOrgId(), "SOP 派发通知",
                        "SOP《" + sop.getTitle() + "》已派发给 " + assigneeId + "。");
            }
        }
        return results;
    }

    /**
     * 查询当前用户发起的派发
     * @param userId 用户ID（派发人）
     * @return 派发记录列表（含执行单状态）
     */
    @Override
    public List<DispatchView> getMyDispatches(Long userId) {
        List<SopDispatch> dispatches = dispatchMapper.selectList(
                new LambdaQueryWrapper<SopDispatch>()
                        .eq(SopDispatch::getDispatcherId, userId)
                        .orderByDesc(SopDispatch::getCreatedAt));
        return toViews(dispatches);
    }

    /**
     * 查询派发给当前用户的任务
     * @param userId 用户ID（被指派人）
     * @return 派发记录列表（含执行单状态）
     */
    @Override
    public List<DispatchView> getReceivedDispatches(Long userId) {
        List<SopDispatch> dispatches = dispatchMapper.selectList(
                new LambdaQueryWrapper<SopDispatch>()
                        .eq(SopDispatch::getAssigneeId, userId)
                        .orderByDesc(SopDispatch::getCreatedAt));
        return toViews(dispatches);
    }

    /**
     * 把派发记录与执行单状态、SOP 标题、人员昵称拼成视图
     */
    private List<DispatchView> toViews(List<SopDispatch> dispatches) {
        if (dispatches == null || dispatches.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> executionIds = dispatches.stream()
                .map(SopDispatch::getExecutionId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, SopExecution> executionMap = executionIds.isEmpty() ? Map.of()
                : executionMapper.selectBatchIds(executionIds).stream()
                        .collect(Collectors.toMap(SopExecution::getId, Function.identity()));

        Set<Long> sopIds = dispatches.stream()
                .map(SopDispatch::getTemplateId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Sop> sopMap = sopIds.isEmpty() ? Map.of()
                : sopMapper.selectBatchIds(sopIds).stream().collect(Collectors.toMap(Sop::getId, Function.identity()));

        Set<Long> userIds = new HashSet<>();
        dispatches.forEach(d -> {
            if (d.getAssigneeId() != null) userIds.add(d.getAssigneeId());
            if (d.getDispatcherId() != null) userIds.add(d.getDispatcherId());
        });
        Map<Long, User> userMap = userIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(userIds).stream().collect(Collectors.toMap(User::getId, Function.identity()));

        List<DispatchView> views = new ArrayList<>(dispatches.size());
        for (SopDispatch d : dispatches) {
            SopExecution exec = d.getExecutionId() != null ? executionMap.get(d.getExecutionId()) : null;
            Sop sop = d.getTemplateId() != null ? sopMap.get(d.getTemplateId()) : null;
            User assignee = d.getAssigneeId() != null ? userMap.get(d.getAssigneeId()) : null;
            User dispatcher = d.getDispatcherId() != null ? userMap.get(d.getDispatcherId()) : null;
            views.add(DispatchView.builder()
                    .id(d.getId())
                    .sopId(d.getTemplateId())
                    .sopTitle(sop != null ? sop.getTitle() : null)
                    .assigneeId(d.getAssigneeId())
                    .assigneeName(assignee != null ? assignee.getUsername() : null)
                    .executionId(d.getExecutionId())
                    // 状态以执行单为准，派发记录本身不再维护状态
                    .executionStatus(exec != null ? exec.getStatus() : null)
                    .deadline(exec != null ? exec.getDeadline() : null)
                    .dispatchedAt(d.getDispatchedAt())
                    .dispatcherId(d.getDispatcherId())
                    .dispatcherName(dispatcher != null ? dispatcher.getUsername() : null)
                    .build());
        }
        return views;
    }
}
