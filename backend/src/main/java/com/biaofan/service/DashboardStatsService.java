package com.biaofan.service;

import com.biaofan.dto.DashboardStatsDTO;
import java.util.List;
import java.util.Map;

/**
 * 仪表盘统计服务接口
 * 提供SOP执行数据的统计和趋势分析功能
 * 统计范围：orgId 为空时为当前用户可见的执行记录，否则为指定组织（需为组织成员）
 */
public interface DashboardStatsService {
    /**
     * 获取仪表盘统计数据
     * 包含今日完成数、逾期数等汇总信息
     * @param userId 当前用户ID
     * @param orgId 组织ID（可为空，表示个人范围）
     * @return 统计数据DTO
     */
    DashboardStatsDTO getDashboardStats(Long userId, Long orgId);
    /**
     * 获取执行趋势数据
     * @param userId 当前用户ID
     * @param orgId 组织ID（可为空）
     * @param days 统计天数（1-90）
     * @return 趋势数据点列表
     */
    List<DashboardStatsDTO.TrendPoint> getTrend(Long userId, Long orgId, int days);
    /**
     * 获取成员排行榜（最近 30 天已完成执行数）
     * @param userId 当前用户ID
     * @param orgId 组织ID（可为空）
     * @param limit 返回数量限制（1-100）
     * @return 成员统计数据列表
     */
    List<DashboardStatsDTO.MemberStat> getLeaderboard(Long userId, Long orgId, int limit);

    /**
     * 团队看板（4.1）：指定组织的成员执行概况 + 逾期任务列表（需为组织成员）
     * @param userId 当前用户ID
     * @param orgId 组织ID
     * @return members 成员执行概况（总数 / 完成 / 进行中 / 逾期 / 完成率），overdue 逾期任务
     */
    Map<String, Object> getTeamOverview(Long userId, Long orgId);
}
