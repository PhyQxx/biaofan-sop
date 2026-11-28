package com.biaofan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.biaofan.entity.GamificationScoreHistory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
/**
 * 积分历史Mapper接口
 *
 * <p>用于访问 gamification_score_history 表，提供用户积分变动历史记录的基本CRUD操作</p>
 *
 * @author biaofan
 * @see BaseMapper
 */
@Mapper
public interface GamificationScoreHistoryMapper extends BaseMapper<GamificationScoreHistory> {

    /**
     * 统计某时间之后每个用户获得的积分（周期榜）
     * orgId 为空时只统计个人空间（org_id IS NULL）
     *
     * @param since 起始时间
     * @param orgId 组织ID（可为空）
     * @return userId / score 两列，按积分倒序，最多 20 条
     */
    @Select("<script>SELECT user_id AS userId, SUM(amount) AS score FROM gamification_score_history " +
            "WHERE amount &gt; 0 AND created_at &gt;= #{since} " +
            "<if test='orgId == null'>AND org_id IS NULL </if>" +
            "<if test='orgId != null'>AND org_id = #{orgId} </if>" +
            "GROUP BY user_id ORDER BY score DESC LIMIT 20</script>")
    List<Map<String, Object>> sumEarnedByUserSince(@Param("since") LocalDateTime since, @Param("orgId") Long orgId);
}
