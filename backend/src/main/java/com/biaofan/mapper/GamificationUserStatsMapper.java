package com.biaofan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.biaofan.entity.GamificationUserStats;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 用户积分统计Mapper接口
 *
 * <p>用于访问 gamification_user_stats 表，提供用户积分账户的基本CRUD操作。
 * 积分的增减一律使用原子 SQL，避免并发时读改写互相覆盖或超额扣减。</p>
 *
 * @author biaofan
 * @see BaseMapper
 */
@Mapper
public interface GamificationUserStatsMapper extends BaseMapper<GamificationUserStats> {
    /**
     * 原子扣减积分（按积分账户行，同一用户在每个组织各有一个账户）
     *
     * @param id 积分账户ID
     * @param price 本次扣减的积分数量
     * @return 影响行数，1表示扣减成功，0表示余额不足或账户不存在
     */
    // H-10: 原子扣减积分，防止并发超额使用
    @Update("UPDATE gamification_user_stats SET available_score = available_score - #{price} WHERE id = #{id} AND available_score >= #{price}")
    int deductScoreById(@Param("id") Long id, @Param("price") int price);

    /**
     * 原子累加经验与积分，并刷新活跃时间
     *
     * @param id 积分账户ID
     * @param exp 增加的经验
     * @param score 增加的积分（总积分与可用积分同时增加）
     * @return 影响行数
     */
    @Update("UPDATE gamification_user_stats SET exp = exp + #{exp}, total_score = total_score + #{score}, "
            + "available_score = available_score + #{score}, last_active_at = NOW(), updated_at = NOW() WHERE id = #{id}")
    int addScoreExp(@Param("id") Long id, @Param("exp") int exp, @Param("score") int score);

    /**
     * 升级：扣除升级已消耗的经验并写入新等级、段位
     * 当前经验不足时不生效，防止并发升级时重复扣除
     *
     * @param id 积分账户ID
     * @param consumedExp 升级消耗的经验
     * @param level 新等级
     * @param rank 新段位
     * @param streakDays 连续执行天数
     * @return 影响行数
     */
    @Update("UPDATE gamification_user_stats SET exp = exp - #{consumedExp}, level = #{level}, `rank` = #{rank}, "
            + "streak_days = #{streakDays}, updated_at = NOW() WHERE id = #{id} AND exp >= #{consumedExp}")
    int applyLevelUp(@Param("id") Long id, @Param("consumedExp") int consumedExp,
                     @Param("level") int level, @Param("rank") String rank, @Param("streakDays") int streakDays);
}
