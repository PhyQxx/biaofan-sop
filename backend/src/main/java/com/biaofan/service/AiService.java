package com.biaofan.service;

import com.biaofan.dto.ai.AiChatRequest;
import com.biaofan.entity.AiModelConfig;
import java.util.List;

/**
 * AI 模型配置服务接口
 */
public interface AiService {

    /**
     * 获取用户的 AI 模型配置（优先用户级，否则全局）
     */
    AiModelConfig getEffectiveConfig(Long userId);

    /**
     * 全局（平台级）AI 配置，未启用时为 null。
     * 知识库索引与组织问答的向量化统一使用它，保证向量维度一致。
     */
    AiModelConfig getGlobalConfig();

    /**
     * 获取用户配置（可为空）
     */
    AiModelConfig getUserConfig(Long userId);

    /**
     * 保存/更新用户 AI 配置
     */
    void saveConfig(Long userId, AiModelConfig config);

    /**
     * 删除用户 AI 配置
     */
    void deleteConfig(Long userId);

    /**
     * 保存/更新全局 AI 配置
     */
    void saveGlobalConfig(AiModelConfig config);

    /**
     * 删除全局 AI 配置
     */
    void deleteGlobalConfig(Long id);

    /**
     * 通用对话接口
     */
    String chat(Long userId, AiChatRequest request);

    /**
     * 流式对话（4.5）：在给定的 emitter 上推送 delta / done 事件
     * 异步执行（taskExecutor），不阻塞调用线程
     * @param userId 用户ID（限流与用量统计）
     * @param request 对话请求
     * @param emitter SSE 输出通道
     */
    void chatStream(Long userId, AiChatRequest request, org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter);
}
