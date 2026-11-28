package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.entity.ScheduleTask;
import com.biaofan.entity.Sop;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.exception.NotFoundException;
import com.biaofan.mapper.ScheduleTaskMapper;
import com.biaofan.mapper.SopMapper;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.ScheduleTaskService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 定时任务服务实现类
 * 管理SOP的Cron表达式定时调度配置，支持任务的创建、删除、启用/禁用
 * 提供下次触发时间的计算，支持标准cron语法
 *
 * @author biaofan
 */

/**
 * 周期任务服务实现
 * - 管理 ScheduleTask（周期任务配置）的 CRUD
 * - 计算下次触发时间
 * - 供 ScheduleTaskJob 调用生成 SopInstance
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleTaskServiceImpl implements ScheduleTaskService {

    private final ScheduleTaskMapper scheduleTaskMapper;
    private final SopMapper sopMapper;
    private final SopAccessService sopAccessService;
    private final OrganizationService organizationService;

    /**
     * 获取SOP关联的定时任务
     * @param sopId SOP ID
     * @param userId 用户ID
     * @return 定时任务实体
     */
    @Override
    public ScheduleTask getBySopId(Long sopId, Long userId) {
        if (userId == null) return null;
        return scheduleTaskMapper.selectOne(new LambdaQueryWrapper<ScheduleTask>()
                .eq(ScheduleTask::getSopId, sopId)
                .eq(ScheduleTask::getUserId, userId));
    }

    /**
     * 创建或更新SOP定时任务
     * @param sopId SOP ID
     * @param userId 用户ID
     * @param cronExpression Cron表达式
     */
    @Override
    public void create(Long sopId, Long userId, String cronExpression, List<Long> assigneeIds) {
        // 只有 SOP 的创建者或所在组织的管理员可以配置定时任务
        Sop sop = sopMapper.selectById(sopId);
        if (sop == null) throw new NotFoundException("SOP不存在");
        sopAccessService.assertCanEdit(sop, userId);

        String assigneeIdsJson = null;
        if (assigneeIds != null && !assigneeIds.isEmpty()) {
            if (sop.getOrgId() == null) {
                throw new RuntimeException("个人 SOP 不能指派给他人，请先转移至组织");
            }
            List<Long> distinct = assigneeIds.stream().filter(Objects::nonNull).distinct().toList();
            for (Long assigneeId : distinct) {
                if (!organizationService.isMember(assigneeId, sop.getOrgId())) {
                    throw new RuntimeException("指派人 " + assigneeId + " 不是该组织成员");
                }
            }
            try {
                assigneeIdsJson = new ObjectMapper().writeValueAsString(distinct);
            } catch (Exception e) {
                throw new RuntimeException("指派人保存失败");
            }
        }

        // Validate cron expression before saving
        LocalDateTime nextFireTime = calcNextFireTime(cronExpression);
        if (nextFireTime == null) {
            throw new RuntimeException("无效的Cron表达式: " + cronExpression);
        }

        // 删除旧的
        scheduleTaskMapper.delete(new LambdaQueryWrapper<ScheduleTask>()
                .eq(ScheduleTask::getSopId, sopId)
                .eq(ScheduleTask::getUserId, userId));

        ScheduleTask task = new ScheduleTask();
        task.setSopId(sopId);
        task.setUserId(userId);
        task.setCronExpression(cronExpression);
        task.setNextFireTime(nextFireTime);
        task.setEnabled(1);
        task.setAssigneeIds(assigneeIdsJson);
        scheduleTaskMapper.insert(task);
    }

    /**
     * 删除SOP定时任务
     * @param sopId SOP ID
     * @param userId 用户ID
     */
    @Override
    public void delete(Long sopId, Long userId) {
        scheduleTaskMapper.delete(new LambdaQueryWrapper<ScheduleTask>()
                .eq(ScheduleTask::getSopId, sopId)
                .eq(ScheduleTask::getUserId, userId));
    }

    /**
     * 启用或禁用定时任务
     * @param id 任务ID
     * @param userId 用户ID
     * @param enabled 是否启用（1启用，0禁用）
     */
    @Override
    public void updateEnabled(Long id, Long userId, Integer enabled) {
        ScheduleTask task = scheduleTaskMapper.selectById(id);
        if (task == null) throw new NotFoundException("定时任务不存在");
        if (!task.getUserId().equals(userId)) throw new ForbiddenException("无权操作该定时任务");
        if (enabled == null || (enabled != 0 && enabled != 1)) {
            throw new RuntimeException("enabled 取值只能为 0 或 1");
        }
        task.setEnabled(enabled);
        if (enabled == 1) {
            task.setNextFireTime(calcNextFireTime(task.getCronExpression()));
        }
        scheduleTaskMapper.updateById(task);
    }

    /**
     * 获取已达触发时间的定时任务
     * @return 待执行任务列表
     */
    @Override
    public List<ScheduleTask> getDueTasks() {
        return scheduleTaskMapper.findDueTasks(LocalDateTime.now());
    }

    /**
     * 获取当前用户的定时任务列表
     * @param userId 用户ID
     * @return 任务列表
     */
    @Override
    public List<ScheduleTask> getMyTasks(Long userId) {
        return scheduleTaskMapper.selectList(new LambdaQueryWrapper<ScheduleTask>()
                .eq(ScheduleTask::getUserId, userId)
                .orderByDesc(ScheduleTask::getCreatedAt));
    }

    /**
     * 更新任务的下次触发时间
     * @param id 任务ID
     * @param cronExpression Cron表达式
     */
    @Override
    public void advanceNextFireTime(Long id, String cronExpression) {
        ScheduleTask task = scheduleTaskMapper.selectById(id);
        if (task != null) {
            task.setNextFireTime(calcNextFireTime(cronExpression));
            scheduleTaskMapper.updateById(task);
        }
    }

    /**
     * 根据Cron表达式计算下次触发时间
     * @param cronExpression Cron表达式（分 时 日 月 周）
     * @return 下次触发时间
     */
    /**
     * 根据Cron表达式计算下次触发时间
     * 使用标准 cron 语法，支持星号、?、步长（如每 5 分钟）、区间 a-b、列表 a,b、L、W 等写法。
     * 表达式为「分 时 日 月 周」五段式（秒位按 0 处理），也兼容六段式。
     * 周字段取值 1-7 表示周一到周日。
     *
     * @param cronExpression Cron表达式
     * @return 下次触发时间，表达式无效时返回 null
     */
    static LocalDateTime calcNextFireTime(String cronExpression) {
        if (cronExpression == null || cronExpression.isBlank()) return null;
        try {
            String trimmed = cronExpression.trim();
            // Spring 的 CronExpression 要求六段（含秒位）
            String expression = trimmed.split("\\s+").length == 5 ? "0 " + trimmed : trimmed;
            ZonedDateTime next = CronExpression.parse(expression).next(ZonedDateTime.now());
            return next != null ? next.toLocalDateTime() : null;
        } catch (IllegalArgumentException e) {
            log.warn("Failed to parse cron expression '{}': {}", cronExpression, e.getMessage());
            return null; // Return null to indicate invalid
        }
    }
}
