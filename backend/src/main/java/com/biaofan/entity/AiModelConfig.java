package com.biaofan.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * AI 模型配置实体类
 * 支持多模型切换：DeepSeek / GLM(智谱) / MiniMax
 */
@Data
@TableName("ai_model_config")
public class AiModelConfig {
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 用户ID，NULL 表示全局配置 */
    private Long userId;
    /** 模型类型：deepseek / glm / minimax */
    private String modelType;
    /** API 地址 */
    private String apiUrl;
    /**
     * API Key（数据库与 Redis 缓存中需要完整保存）
     * 注意：实体不能标记为 WRITE_ONLY，否则从缓存反序列化后 Key 会丢失；
     * 返回给前端时由 Controller 置空。
     */
    private String apiKey;
    /** 模型名称，如 deepseek-chat / glm-4-flash / abab6.5s-chat */
    private String modelName;
    /** 向量模型名称，为空时使用该类型的默认向量模型 */
    private String embeddingModelName;
    /** 系统提示词 */
    private String systemPrompt;
    /** 是否启用 */
    private Boolean enabled;
    /** 温度参数 */
    private Float temperature;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
