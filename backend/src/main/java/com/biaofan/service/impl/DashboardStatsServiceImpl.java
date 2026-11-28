package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.dto.DashboardStatsDTO;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopExecution;
import com.biaofan.entity.User;
import com.biaofan.mapper.SopExecutionMapper;
import com.biaofan.mapper.SopMapper;
import com.biaofan.mapper.UserMapper;
import com.biaofan.service.DashboardStatsService;
import com.biaofan.service.ExecutionScopeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 仪表盘统计服务实现类
 * 提供今日/总体执行数据、趋势图、排行榜等Dashboard数据
 * 所有统计都限定在调用者的可见范围内：orgId 为空取"我的"，否则取指定组织
 *
 * @author biaofan
 */
@Service
@RequiredArgsConstructor
public class DashboardStatsServiceImpl implements DashboardStatsService {

    /** 趋势统计天数上限 */
    private static final int MAX_TREND_DAYS = 90;
    /** 排行榜条数上限 */
    private static final int MAX_LEADERBOARD_SIZE = 100;
    /** 排行榜统计最近多少天 */
    private static final int LEADERBOARD_DAYS = 30;

    private final SopExecutionMapper executionMapper;
    private final SopMapper sopMapper;
    private final UserMapper userMapper;
    private final ExecutionScopeService executionScopeService;
    private final com.biaofan.service.OrganizationService organizationService;

    /**
     * 获取仪表盘统计数据
     * @param userId 当前用户ID
     * @param orgId 组织ID（可为空，表示个人范围）
     * @return 包含今日数据、总体数据、趋势、排行榜等
     */
    @Override
    public DashboardStatsDTO getDashboardStats(Long userId, Long orgId) {
        DashboardStatsDTO dto = new DashboardStatsDTO();
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        ExecutionScopeService.Scope scope = executionScopeService.resolve(userId, orgId);

        // 今日概况
        dto.setTodayTotal(count(scope, w -> w.ge(SopExecution::getCreatedAt, todayStart)));
        dto.setTodayCompleted(count(scope, w -> w.ge(SopExecution::getCompletedAt, todayStart)
                .eq(SopExecution::getStatus, "completed")));
        // 今日逾期完成：截止时间早于完成时间
        dto.setTodayOverdue(count(scope, w -> w.ge(SopExecution::getCompletedAt, todayStart)
                .eq(SopExecution::getStatus, "completed")
                .isNotNull(SopExecution::getDeadline)
                .apply("deadline < completed_at")));

        // 待执行 / 已完成
        int pending = count(scope, w -> w.eq(SopExecution::getStatus, "pending"));
        dto.setPendingCount(pending);
        int completed = count(scope, w -> w.eq(SopExecution::getStatus, "completed"));
        dto.setCompletedCount(completed);

        int total = count(scope, w -> { });
        dto.setCompletionRate(total > 0 ? Math.round((double) completed / total * 1000) / 10.0 : 0.0);

        // 参与执行的成员数
        dto.setTotalMembers(countActiveMembers(scope));

        // SOP 数量：组织范围取组织内全部 SOP，否则取当前用户创建的 SOP
        LambdaQueryWrapper<Sop> sopQuery = orgId != null
                ? new LambdaQueryWrapper<Sop>().eq(Sop::getOrgId, orgId)
                : new LambdaQueryWrapper<Sop>().eq(Sop::getUserId, userId);
        Long sopCount = sopMapper.selectCount(sopQuery);
        dto.setTotalSOPs(sopCount != null ? Math.toIntExact(sopCount) : 0);

        // 近7日趋势与 TOP 成员
        dto.setTrend(getTrend(userId, orgId, 7));
        dto.setTopMembers(getLeaderboard(userId, orgId, 5));
        return dto;
    }

    /**
     * 获取执行完成率趋势
     * @param days 统计天数（1-90）
     * @return 每日趋势数据点列表
     */
    @Override
    public List<DashboardStatsDTO.TrendPoint> getTrend(Long userId, Long orgId, int days) {
        int window = Math.max(1, Math.min(days, MAX_TREND_DAYS));
        LocalDate today = LocalDate.now();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd");

        // 初始化日期区间，补零
        Map<String, DashboardStatsDTO.TrendPoint> pointMap = new LinkedHashMap<>();
        for (int i = window - 1; i >= 0; i--) {
            DashboardStatsDTO.TrendPoint p = new DashboardStatsDTO.TrendPoint();
            p.setDate(today.minusDays(i).format(fmt));
            p.setTotal(0);
            p.setCompleted(0);
            p.setRate(0.0);
            pointMap.put(p.getDate(), p);
        }

        // 只取区间内完成的记录，按完成日期聚合
        LambdaQueryWrapper<SopExecution> q = executionScopeService.resolve(userId, orgId).query()
                .select(SopExecution::getCompletedAt, SopExecution::getStatus)
                .ge(SopExecution::getCompletedAt, today.minusDays(window - 1).atStartOfDay());
        for (SopExecution e : executionMapper.selectList(q)) {
            if (e.getCompletedAt() == null) continue;
            DashboardStatsDTO.TrendPoint p = pointMap.get(e.getCompletedAt().toLocalDate().format(fmt));
            if (p == null) continue;
            p.setTotal(p.getTotal() + 1);
            if ("completed".equals(e.getStatus())) {
                p.setCompleted(p.getCompleted() + 1);
            }
        }

        for (DashboardStatsDTO.TrendPoint p : pointMap.values()) {
            p.setRate(p.getTotal() > 0 ? Math.round((double) p.getCompleted() / p.getTotal() * 1000) / 10.0 : 0.0);
        }
        return new ArrayList<>(pointMap.values());
    }

    /**
     * 获取成员排行榜（最近 30 天已完成执行数）
     * @param limit 返回数量（1-100）
     * @return 成员统计数据列表
     */
    @Override
    public List<DashboardStatsDTO.MemberStat> getLeaderboard(Long userId, Long orgId, int limit) {
        int size = Math.max(1, Math.min(limit, MAX_LEADERBOARD_SIZE));
        LocalDateTime since = LocalDateTime.now().minusDays(LEADERBOARD_DAYS);

        // [0] = 完成数，[1] = 逾期完成数
        LambdaQueryWrapper<SopExecution> q = executionScopeService.resolve(userId, orgId).query()
                .select(SopExecution::getExecutorId, SopExecution::getCompletedAt, SopExecution::getDeadline)
                .eq(SopExecution::getStatus, "completed")
                .ge(SopExecution::getCompletedAt, since);
        Map<Long, int[]> counter = new LinkedHashMap<>();
        for (SopExecution e : executionMapper.selectList(q)) {
            int[] counts = counter.computeIfAbsent(e.getExecutorId(), k -> new int[2]);
            counts[0]++;
            if (e.getDeadline() != null && e.getCompletedAt() != null && e.getDeadline().isBefore(e.getCompletedAt())) {
                counts[1]++;
            }
        }

        List<Map.Entry<Long, int[]>> top = counter.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue()[0], a.getValue()[0]))
                .limit(size)
                .toList();
        if (top.isEmpty()) return new ArrayList<>();

        // 批量获取用户信息，一次查询替代循环内N次查询
        List<Long> userIds = top.stream().map(Map.Entry::getKey).toList();
        Map<Long, User> userMap = userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        List<DashboardStatsDTO.MemberStat> result = new ArrayList<>();
        int rank = 1;
        for (Map.Entry<Long, int[]> entry : top) {
            DashboardStatsDTO.MemberStat s = new DashboardStatsDTO.MemberStat();
            s.setUserId(entry.getKey());
            User user = userMap.get(entry.getKey());
            s.setUsername(user != null ? user.getUsername() : "用户" + entry.getKey());
            s.setCompletedCount(entry.getValue()[0]);
            s.setOverdueCount(entry.getValue()[1]);
            s.setRank(rank++);
            // 按时完成率 = (完成数 - 逾期完成数) / 完成数
            s.setCompletionRate(s.getCompletedCount() > 0
                    ? Math.round((double) (s.getCompletedCount() - s.getOverdueCount()) / s.getCompletedCount() * 1000) / 10.0
                    : 0.0);
            result.add(s);
        }
        return result;
    }

    /**
     * 在可见范围内统计执行记录数
     */
    private int count(ExecutionScopeService.Scope scope, Consumer<LambdaQueryWrapper<SopExecution>> condition) {
        LambdaQueryWrapper<SopExecution> q = scope.query();
        condition.accept(q);
        Long c = executionMapper.selectCount(q);
        return c != null ? Math.toIntExact(c) : 0;
    }

    /**
     * 可见范围内有待执行或已完成记录的执行人数
     */
    private int countActiveMembers(ExecutionScopeService.Scope scope) {
        LambdaQueryWrapper<SopExecution> q = scope.query()
                .select(SopExecution::getExecutorId)
                .in(SopExecution::getStatus, "pending", "completed")
                .groupBy(SopExecution::getExecutorId);
        return executionMapper.selectObjs(q).size();
    }

    /**
     * 团队看板：按组织聚合每个成员的执行概况，并列出逾期任务（4.1）
     */
    @Override
    public Map<String, Object> getTeamOverview(Long userId, Long orgId) {
        ExecutionScopeService.Scope scope = executionScopeService.resolve(userId, orgId);
        List<SopExecution> execs = executionMapper.selectList(scope.query()
                .select(SopExecution::getExecutorId, SopExecution::getStatus, SopExecution::getSopId, SopExecution::getId)
                .orderByDesc(SopExecution::getCreatedAt));

        // 批量取成员昵称与角色
        java.util.Set<Long> executorIds = execs.stream()
                .map(SopExecution::getExecutorId).collect(java.util.stream.Collectors.toSet());
        Map<Long, User> userMap = executorIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(executorIds).stream()
                        .collect(java.util.stream.Collectors.toMap(User::getId, u -> u));

        // 按成员聚合
        java.util.Map<Long, DashboardStatsDTO.TeamMemberStat> byUser = new java.util.LinkedHashMap<>();
        for (SopExecution e : execs) {
            DashboardStatsDTO.TeamMemberStat stat = byUser.computeIfAbsent(e.getExecutorId(), k -> {
                DashboardStatsDTO.TeamMemberStat s = new DashboardStatsDTO.TeamMemberStat();
                s.setUserId(k);
                User u = userMap.get(k);
                s.setUsername(u != null ? u.getUsername() : "用户" + k);
                return s;
            });
            stat.setTotalCount(stat.getTotalCount() + 1);
            String status = e.getStatus();
            if ("completed".equals(status)) stat.setCompletedCount(stat.getCompletedCount() + 1);
            else if ("in_progress".equals(status) || "pending".equals(status)) stat.setInProgressCount(stat.getInProgressCount() + 1);
            else if ("overdue".equals(status)) stat.setOverdueCount(stat.getOverdueCount() + 1);
        }
        for (DashboardStatsDTO.TeamMemberStat s : byUser.values()) {
            s.setRole(organizationService.getMemberRole(orgId, s.getUserId()));
            s.setCompletionRate(s.getTotalCount() > 0
                    ? Math.round((double) s.getCompletedCount() / s.getTotalCount() * 1000) / 10.0 : 0.0);
        }
        List<DashboardStatsDTO.TeamMemberStat> members = new ArrayList<>(byUser.values());
        members.sort((a, b) -> b.getCompletedCount() - a.getCompletedCount());

        // 逾期任务（带 SOP 标题）
        List<Map<String, Object>> overdue = new ArrayList<>();
        java.util.Set<Long> overdueSopIds = execs.stream()
                .filter(e -> "overdue".equals(e.getStatus()))
                .map(SopExecution::getSopId).collect(java.util.stream.Collectors.toSet());
        Map<Long, Sop> sopMap = overdueSopIds.isEmpty() ? Map.of()
                : sopMapper.selectBatchIds(overdueSopIds).stream().collect(java.util.stream.Collectors.toMap(Sop::getId, s -> s));
        for (SopExecution e : execs) {
            if (!"overdue".equals(e.getStatus())) continue;
            User u = userMap.get(e.getExecutorId());
            Sop sop = sopMap.get(e.getSopId());
            overdue.add(Map.of(
                    "executionId", e.getId(),
                    "sopTitle", sop != null ? sop.getTitle() : "未知",
                    "executorName", u != null ? u.getUsername() : "用户" + e.getExecutorId(),
                    "executorId", e.getExecutorId()));
        }

        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("members", members);
        result.put("overdue", overdue);
        return result;
    }
}
