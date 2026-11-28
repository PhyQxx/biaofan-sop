package com.biaofan.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 调用用量日志（4.9）
 */
@Data
@TableName("ai_call_log")
public class AiCallLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String modelType;
    private String modelName;
    /** 调用入口（chat 等） */
    private String endpoint;
    private Integer durationMs;
    /** 1 成功 0 失败 */
    private Integer success;
    private LocalDateTime createdAt;
}
