package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.ai.AiModel;
import com.biaofan.ai.AiModelFactory;
import com.biaofan.ai.AiResult;
import com.biaofan.entity.AiModelConfig;
import com.biaofan.mapper.AiModelConfigMapper;
import com.biaofan.service.AiService;
import com.biaofan.service.UrlSafetyService;
import com.biaofan.dto.ai.AiChatRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/**
 * AI 服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiServiceImpl implements AiService {

    private final AiModelConfigMapper configMapper;
    private final AiModelFactory aiModelFactory;
    private final UrlSafetyService urlSafetyService;
    private final com.biaofan.mapper.AiCallLogMapper aiCallLogMapper;
    private final org.springframework.core.task.TaskExecutor taskExecutor;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StringRedisTemplate redisTemplate;

    /** 每小时对话次数上限（按分钟计的通用限流见 AiRateLimitService） */
    private static final int MAX_AI_CHATS_PER_HOUR = 20;
    private static final Duration HOURLY_QUOTA_WINDOW = Duration.ofHours(1);

    @Override
    @Cacheable(value = "aiConfig", key = "#userId")
    public AiModelConfig getEffectiveConfig(Long userId) {
        log.info("[AI Config] 开始获取生效配置 userId={}", userId);
        AiModelConfig userConfig = getEnabledUserConfig(userId);
        if (userConfig != null) {
            // 用户级配置的地址会被服务端直接请求，历史数据也要校验，防止指向内网
            assertSafeUserApiUrl(userConfig);
            log.info("[AI Config] 使用用户级配置: id={}, type={}", userConfig.getId(), userConfig.getModelType());
            return userConfig;
        }

        // 查全局配置（user_id = NULL）
        AiModelConfig globalConfig = getGlobalConfig();
        if (globalConfig == null) {
            log.error("[AI Config] 未发现全局配置");
            throw new RuntimeException("未配置全局 AI 模型，请前往管理员后台 → AI模型配置 进行设置");
        }
        log.info("[AI Config] 使用全局配置: id={}, type={}", globalConfig.getId(), globalConfig.getModelType());
        return globalConfig;
    }

    @Override
    @Cacheable(value = "aiConfig", key = "'global'")
    public AiModelConfig getGlobalConfig() {
        return configMapper.selectOne(new LambdaQueryWrapper<AiModelConfig>()
                .isNull(AiModelConfig::getUserId)
                .eq(AiModelConfig::getEnabled, true)
                .last("LIMIT 1"));
    }

    @Override
    public AiModelConfig getUserConfig(Long userId) {
        // 返回任意启用状态的用户配置，便于用户查看并重新启用
        return configMapper.selectOne(new LambdaQueryWrapper<AiModelConfig>()
                .eq(AiModelConfig::getUserId, userId)
                .last("LIMIT 1"));
    }

    private AiModelConfig getEnabledUserConfig(Long userId) {
        return configMapper.selectOne(new LambdaQueryWrapper<AiModelConfig>()
                .eq(AiModelConfig::getUserId, userId)
                .eq(AiModelConfig::getEnabled, true)
                .last("LIMIT 1"));
    }

    /**
     * 用户级配置的接口地址会被服务端直接请求，必须排除内网、本机等地址（防止 SSRF）
     */
    private void assertSafeUserApiUrl(AiModelConfig config) {
        if (config.getApiUrl() != null && !config.getApiUrl().isBlank()
                && !urlSafetyService.isSafeOutboundUrl(config.getApiUrl())) {
            throw new RuntimeException("用户级 AI 配置的 API 地址不合法，请重新保存");
        }
    }

    @Override
    @CacheEvict(value = "aiConfig", key = "#userId")
    public void saveConfig(Long userId, AiModelConfig config) {
        assertSafeUserApiUrl(config);
        AiModelConfig existing = getUserConfig(userId);
        if (existing != null) {
            existing.setModelType(config.getModelType());
            existing.setApiUrl(config.getApiUrl());
            // 只有当传入的 Key 不为空时才更新
            if (config.getApiKey() != null && !config.getApiKey().isBlank()) {
                existing.setApiKey(config.getApiKey());
            }
            existing.setModelName(config.getModelName());
            existing.setSystemPrompt(config.getSystemPrompt());
            existing.setTemperature(config.getTemperature());
            existing.setEnabled(config.getEnabled());
            existing.setUpdatedAt(LocalDateTime.now());
            configMapper.updateById(existing);
        } else {
            config.setUserId(userId);
            config.setCreatedAt(LocalDateTime.now());
            config.setUpdatedAt(LocalDateTime.now());
            if (config.getEnabled() == null) config.setEnabled(true);
            configMapper.insert(config);
        }
    }

    @Override
    @CacheEvict(value = "aiConfig", key = "#userId")
    public void deleteConfig(Long userId) {
        configMapper.delete(new LambdaQueryWrapper<AiModelConfig>()
                .eq(AiModelConfig::getUserId, userId));
    }

    @Override
    @CacheEvict(value = "aiConfig", allEntries = true)
    @Transactional
    public void saveGlobalConfig(AiModelConfig config) {
        log.info("[AI Config] 保存全局配置: type={}, name={}", config.getModelType(), config.getModelName());
        AiModelConfig existing = configMapper.selectOne(
            new LambdaQueryWrapper<AiModelConfig>()
                .isNull(AiModelConfig::getUserId)
                .last("LIMIT 1")
        );
        if (existing != null) {
            existing.setModelType(config.getModelType());
            existing.setApiUrl(config.getApiUrl());
            // 只有当传入的 Key 不为空时才更新，防止 UI 编辑时误覆盖
            if (config.getApiKey() != null && !config.getApiKey().isBlank()) {
                existing.setApiKey(config.getApiKey());
            }
            existing.setModelName(config.getModelName());
            existing.setSystemPrompt(config.getSystemPrompt());
            existing.setTemperature(config.getTemperature());
            existing.setEnabled(config.getEnabled());
            existing.setUpdatedAt(LocalDateTime.now());
            configMapper.updateById(existing);
        } else {
            config.setUserId(null);
            config.setCreatedAt(LocalDateTime.now());
            config.setUpdatedAt(LocalDateTime.now());
            if (config.getEnabled() == null) config.setEnabled(true);
            configMapper.insert(config);
        }
    }

    @Override
    @CacheEvict(value = "aiConfig", allEntries = true)
    public void deleteGlobalConfig(Long id) {
        log.info("[AI Config] 删除全局配置: id={}", id);
        AiModelConfig config = configMapper.selectById(id);
        if (config != null && config.getUserId() == null) {
            configMapper.deleteById(id);
        }
    }

    @Override
    public String chat(Long userId, AiChatRequest request) {
        // 按小时的对话配额；与控制器按分钟的限流使用不同的键
        String key = "ai_chat_quota:" + userId;
        Long calls = redisTemplate.opsForValue().increment(key);
        if (calls != null && calls == 1) {
            redisTemplate.expire(key, HOURLY_QUOTA_WINDOW);
        }
        if (calls != null && calls > MAX_AI_CHATS_PER_HOUR) {
            throw new RuntimeException("AI 对话次数已达上限，请稍后再试");
        }

        // 模型与接口地址只取已保存的配置，不接受请求级覆盖，防止借服务端访问任意地址
        AiModelConfig config = getEffectiveConfig(userId);

        List<Map<String, String>> messages = new ArrayList<>();

        String systemPrompt = request.getSystemPrompt();
        if (systemPrompt == null || systemPrompt.isBlank()) {
            systemPrompt = "你是一个专业的助手。";
        }
        messages.add(Map.of("role", "system", "content", systemPrompt));
        messages.add(Map.of("role", "user", "content", request.getContent()));

        long start = System.currentTimeMillis();
        AiResult result = aiModelFactory.chat(messages, config);
        // 4.9 AI 用量统计：记录调用结果与耗时
        try {
            com.biaofan.entity.AiCallLog callLog = new com.biaofan.entity.AiCallLog();
            callLog.setUserId(userId);
            callLog.setModelType(config.getModelType());
            callLog.setModelName(config.getModelName());
            callLog.setEndpoint("chat");
            callLog.setDurationMs((int) (System.currentTimeMillis() - start));
            callLog.setSuccess(result.isSuccess() ? 1 : 0);
            callLog.setCreatedAt(LocalDateTime.now());
            aiCallLogMapper.insert(callLog);
        } catch (Exception e) {
            log.warn("[AI Usage] 用量记录写入失败: {}", e.getMessage());
        }
        if (!result.isSuccess()) {
            log.warn("AI调用失败 userId={} error={}", userId, result.getError());
            // 上游返回的原始错误只记日志，不返回给前端
            return "AI服务暂时繁忙，请稍后再试";
        }
        return result.getContent();
    }

    /**
     * 流式对话（4.5）：模型每生成一段内容就推送一次 delta，结束后发 done 事件并记录用量
     */
    @Override
    public void chatStream(Long userId, AiChatRequest request, org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter) {
        // 与同步接口共用每小时配额
        String quotaKey = "ai_chat_quota:" + userId;
        Long calls = redisTemplate.opsForValue().increment(quotaKey);
        if (calls != null && calls == 1) {
            redisTemplate.expire(quotaKey, HOURLY_QUOTA_WINDOW);
        }
        if (calls != null && calls > MAX_AI_CHATS_PER_HOUR) {
            sendStreamEvent(emitter, "error", java.util.Map.of("message", "AI 对话次数已达上限，请稍后再试"));
            emitter.complete();
            return;
        }

        // 模型与接口地址只取已保存的配置
        AiModelConfig config = getEffectiveConfig(userId);

        List<Map<String, String>> messages = new ArrayList<>();
        String systemPrompt = request.getSystemPrompt();
        if (systemPrompt == null || systemPrompt.isBlank()) {
            systemPrompt = "你是一个专业的助手。";
        }
        messages.add(Map.of("role", "system", "content", systemPrompt));
        messages.add(Map.of("role", "user", "content", request.getContent()));

        java.util.concurrent.CompletableFuture.runAsync(() -> {
            long start = System.currentTimeMillis();
            try {
                AiResult result = aiModelFactory.chatStream(messages, config, (delta) ->
                        sendStreamEvent(emitter, "delta", java.util.Map.of("content", delta)));

                try {
                    com.biaofan.entity.AiCallLog callLog = new com.biaofan.entity.AiCallLog();
                    callLog.setUserId(userId);
                    callLog.setModelType(config.getModelType());
                    callLog.setModelName(config.getModelName());
                    callLog.setEndpoint("chatStream");
                    callLog.setDurationMs((int) (System.currentTimeMillis() - start));
                    callLog.setSuccess(result.isSuccess() ? 1 : 0);
                    callLog.setCreatedAt(LocalDateTime.now());
                    aiCallLogMapper.insert(callLog);
                } catch (Exception e) {
                    log.warn("[AI Usage] 用量记录写入失败: {}", e.getMessage());
                }

                if (result.isSuccess() && result.getContent() != null) {
                    sendStreamEvent(emitter, "done", java.util.Map.of("content", result.getContent()));
                } else {
                    sendStreamEvent(emitter, "error", java.util.Map.of("message", "AI服务暂时繁忙，请稍后再试"));
                }
            } catch (Exception e) {
                log.error("[AI Stream] 流式对话异常 userId={}", userId, e);
                sendStreamEvent(emitter, "error", java.util.Map.of("message", "AI服务暂时繁忙，请稍后再试"));
            } finally {
                emitter.complete();
            }
        }, taskExecutor);
    }

    /** 向 emitter 发送一个 SSE 事件；连接已断开时静默忽略 */
    private void sendStreamEvent(org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter,
                                 String event, Object data) {
        try {
            emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter
                    .event().name(event).data(data));
        } catch (Exception ignored) {
        }
    }
}
