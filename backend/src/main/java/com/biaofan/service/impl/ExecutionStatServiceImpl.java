package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.entity.ExecutionStat;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopExecution;
import com.biaofan.mapper.SopExecutionMapper;
import com.biaofan.mapper.SopMapper;
import com.biaofan.service.ExecutionStatService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 执行统计服务实现
 * 按用户（自己创建的 SOP）或全局，提供 SOP 级别的执行次数、完成次数、平均耗时
 * <p>统计是只读的实时计算，不再把结果写回 execution_stat 表；
 * 周期实例被激活后会生成一条执行单，因此只统计执行单，避免实例与执行单重复计数。
 *
 * @author biaofan
 */
@Service
@RequiredArgsConstructor
public class ExecutionStatServiceImpl implements ExecutionStatService {

    /** 全局统计最多加载的 SOP 数量 */
    private static final int GLOBAL_SOP_LIMIT = 10000;

    private final SopMapper sopMapper;
    private final SopExecutionMapper executionMapper;

    /**
     * 获取当前用户创建的 SOP 的执行统计
     * @param userId 用户ID
     * @return 执行统计列表
     */
    @Override
    public List<ExecutionStat> getStats(Long userId) {
        List<Sop> sops = sopMapper.selectList(
                new LambdaQueryWrapper<Sop>().eq(Sop::getUserId, userId)
        );
        return compute(sops);
    }

    /**
     * 获取全局执行统计
     * @return 所有SOP的执行统计列表
     */
    @Override
    public List<ExecutionStat> getGlobalStats() {
        List<Sop> allSops = sopMapper.selectList(
                new LambdaQueryWrapper<Sop>().last("LIMIT " + GLOBAL_SOP_LIMIT));
        return compute(allSops);
    }

    /**
     * 按 SOP 聚合执行单：总数、完成数、平均耗时（分钟）、最近完成时间
     */
    private List<ExecutionStat> compute(List<Sop> sops) {
        if (sops.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, Sop> sopMap = sops.stream().collect(Collectors.toMap(Sop::getId, s -> s));
        Map<Long, List<SopExecution>> execsBySop = executionMapper.selectList(
                        new LambdaQueryWrapper<SopExecution>().in(SopExecution::getSopId, sopMap.keySet()))
                .stream().collect(Collectors.groupingBy(SopExecution::getSopId));

        List<ExecutionStat> stats = new ArrayList<>();
        for (Sop sop : sops) {
            List<SopExecution> execs = execsBySop.getOrDefault(sop.getId(), Collections.emptyList());
            List<SopExecution> completed = execs.stream()
                    .filter(e -> "completed".equals(e.getStatus()))
                    .toList();

            ExecutionStat stat = new ExecutionStat();
            stat.setSopId(sop.getId());
            stat.setSopTitle(sop.getTitle());
            stat.setTotalCount(execs.size());
            stat.setCompletedCount(completed.size());
            stat.setAvgDurationMinutes(avgDurationMinutes(completed));
            stat.setLastExecutedAt(completed.stream()
                    .map(SopExecution::getCompletedAt)
                    .filter(t -> t != null)
                    .max(LocalDateTime::compareTo)
                    .orElse(null));
            stats.add(stat);
        }

        // 最近执行过的排在前面，没有执行记录的按 SOP ID 倒序
        stats.sort(Comparator.comparing(ExecutionStat::getLastExecutedAt,
                Comparator.nullsLast(Comparator.<LocalDateTime>naturalOrder())).reversed());
        return stats;
    }

    private int avgDurationMinutes(List<SopExecution> completed) {
        List<SopExecution> timed = completed.stream()
                .filter(e -> e.getStartedAt() != null && e.getCompletedAt() != null)
                .toList();
        if (timed.isEmpty()) {
            return 0;
        }
        long totalMinutes = timed.stream()
                .mapToLong(e -> Math.max(0, Duration.between(e.getStartedAt(), e.getCompletedAt()).toMinutes()))
                .sum();
        return (int) (totalMinutes / timed.size());
    }
}
