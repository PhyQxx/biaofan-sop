package com.biaofan.dto;

import lombok.Data;
import java.util.List;
import java.util.Map;

/**
 * 仪表盘统计数据DTO
 * 包含SOP执行相关的统计数据和趋势信息
 */
@Data
public class DashboardStatsDTO {
    private int todayTotal;          // 今日待执行总数
    private int todayCompleted;      // 今日已完成
    private int todayOverdue;        // 今日超时
    private int pendingCount;        // 待执行总数（进行中）
    private int completedCount;     // 已完成总数
    private double completionRate;    // 完成率百分比
    private int totalMembers;        // 参与成员数
    private int totalSOPs;          // 活跃SOP数

    // 近7日趋势数据
    private List<TrendPoint> trend;

    // TOP执行人排名
    private List<MemberStat> topMembers;

    /**
     * 趋势数据点
     * 用于展示近7日的SOP执行趋势
     */
    @Data
    public static class TrendPoint {
        private String date;
        private int total;
        private int completed;
        private double rate;
    }

    /**
     * 成员统计数据
     * 用于展示成员SOP执行排名情况
     */
    @Data
    public static class MemberStat {
        private Long userId;
        private String username;
        private int completedCount;
        private int overdueCount;
        private double completionRate;
        private int rank;
    }

    /**
     * 团队看板的成员执行概况（4.1）
     */
    @Data
    public static class TeamMemberStat {
        private Long userId;
        private String username;
        private String role;
        private int totalCount;
        private int completedCount;
        private int inProgressCount;
        private int overdueCount;
        private double completionRate;
    }
}
