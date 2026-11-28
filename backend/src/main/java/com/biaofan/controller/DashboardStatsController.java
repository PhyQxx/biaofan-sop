package com.biaofan.controller;

import com.biaofan.dto.DashboardStatsDTO;
import com.biaofan.service.DashboardStatsService;
import com.biaofan.dto.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 仪表盘统计控制器
 * 提供仪表盘数据、完成率趋势、排行榜等统计功能
 * 统计范围：orgId 为空时为当前用户可见的执行记录，否则为指定组织（需为组织成员）
 */
@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
public class DashboardStatsController {

    private final DashboardStatsService dashboardStatsService;

    /**
     * 获取仪表盘统计数据
     * 包含今日概况、完成率趋势、TOP成员排名等
     * @param userId 当前登录用户ID（从@AuthenticationPrincipal获取）
     * @param orgId 组织ID（可选，为空表示个人范围）
     * @return 仪表盘统计数据
     */
    @GetMapping("/dashboard")
    public Result<DashboardStatsDTO> dashboard(
            @AuthenticationPrincipal Long userId,
            @RequestParam(required = false) Long orgId) {
        return Result.ok(dashboardStatsService.getDashboardStats(userId, orgId));
    }

    /**
     * 获取完成率趋势
     * @param days 统计天数（默认7天，最大90天）
     * @param orgId 组织ID（可选，为空表示个人范围）
     * @return 每日完成率趋势数据列表
     */
    @GetMapping("/trend")
    public Result<List<DashboardStatsDTO.TrendPoint>> trend(
            @AuthenticationPrincipal Long userId,
            @RequestParam(defaultValue = "7") int days,
            @RequestParam(required = false) Long orgId) {
        return Result.ok(dashboardStatsService.getTrend(userId, orgId, days));
    }

    /**
     * 获取执行人排行榜
     * @param limit 返回数量限制（默认10，最大100）
     * @param orgId 组织ID（可选，为空表示个人范围）
     * @return 成员完成情况排行榜
     */
    @GetMapping("/leaderboard")
    public Result<List<DashboardStatsDTO.MemberStat>> leaderboard(
            @AuthenticationPrincipal Long userId,
            @RequestParam(defaultValue = "10") int limit,
            @RequestParam(required = false) Long orgId) {
        return Result.ok(dashboardStatsService.getLeaderboard(userId, orgId, limit));
    }

    /**
     * 团队看板（4.1）：组织成员执行概况 + 逾期任务列表（需为组织成员）
     */
    @GetMapping("/team")
    public Result<Map<String, Object>> teamOverview(
            @AuthenticationPrincipal Long userId,
            @RequestParam Long orgId) {
        return Result.ok(dashboardStatsService.getTeamOverview(userId, orgId));
    }
}
