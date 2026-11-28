package com.biaofan.service;

import com.biaofan.util.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 站内通知的 SSE 实时推送（4.5）
 * <p>EventSource 无法携带 Authorization 头，客户端通过查询参数传 token，
 * 由 {@link #register(Long, String, String)} 自行校验。
 * <p>连接保存在内存中，仅支持单实例部署；多实例部署需引入 Redis Pub/Sub 转发。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationStreamService {

    /** SSE 连接超时时间：0 表示由容器决定（Tomcat 默认 30s 空闲超时，靠心跳保活） */
    private static final long TIMEOUT_MS = 0L;

    private final Map<Long, SseEmitter> emitters = new ConcurrentHashMap<>();
    private final JwtUtil jwtUtil;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    /**
     * 注册通知流连接；token 无效或已过期时返回 null
     */
    public SseEmitter register(Long principalUserId, String token, String client) {
        if (token == null || !jwtUtil.validateToken(token)) {
            return null;
        }
        // EventSource 不带请求头：principal 为空时从 token 解析用户
        Long userId = principalUserId != null ? principalUserId : jwtUtil.getUserId(token);
        if (userId == null) {
            return null;
        }
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        emitters.put(userId, emitter);
        emitter.onCompletion(() -> emitters.remove(userId));
        emitter.onTimeout(() -> emitters.remove(userId));
        try {
            // 立即发一条确认事件，客户端据此认为连接就绪
            emitter.send(SseEmitter.event().name("ready").data("connected"));
        } catch (IOException e) {
            emitters.remove(userId);
        }
        log.info("[SSE] 通知流已连接 userId={} client={} 当前连接数={}", userId, client, emitters.size());
        return emitter;
    }

    /**
     * 向用户推送一条通知事件；连接已断开时静默移除
     */
    public void push(Long userId, String type, String title, String content) {
        SseEmitter emitter = emitters.get(userId);
        if (emitter == null) {
            return;
        }
        try {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "type", type == null ? "" : type,
                    "title", title == null ? "" : title,
                    "content", content == null ? "" : content));
            emitter.send(SseEmitter.event().name("notification").data(payload));
        } catch (Exception e) {
            emitters.remove(userId);
        }
    }

    /**
     * 向所有连接发送心跳，断开的连接会被移除（定时任务调用）
     */
    public void heartbeat() {
        emitters.forEach((userId, emitter) -> {
            try {
                emitter.send(SseEmitter.event().name("ping").data("ping"));
            } catch (Exception e) {
                emitters.remove(userId);
            }
        });
    }

    /** 当前连接数（监控用） */
    public int connectionCount() {
        return emitters.size();
    }
}
