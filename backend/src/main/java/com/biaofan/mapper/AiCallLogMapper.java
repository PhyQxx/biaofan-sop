package com.biaofan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.biaofan.entity.AiCallLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * AI 调用用量 Mapper
 */
@Mapper
public interface AiCallLogMapper extends BaseMapper<AiCallLog> {

    /** 按天汇总调用次数（最近 N 天） */
    @Select("SELECT DATE(created_at) AS day, COUNT(*) AS calls, SUM(success = 0) AS failures " +
            "FROM ai_call_log WHERE created_at >= #{since} GROUP BY DATE(created_at) ORDER BY day DESC")
    List<Map<String, Object>> sumByDay(@Param("since") LocalDateTime since);

    /** 按用户汇总调用次数（最近 N 天，最多 50 人） */
    @Select("SELECT user_id AS userId, COUNT(*) AS calls, MAX(created_at) AS lastCallAt " +
            "FROM ai_call_log WHERE created_at >= #{since} GROUP BY user_id ORDER BY calls DESC LIMIT 50")
    List<Map<String, Object>> sumByUser(@Param("since") LocalDateTime since);
}
