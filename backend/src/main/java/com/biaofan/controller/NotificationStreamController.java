package com.biaofan.controller;

import com.biaofan.service.NotificationStreamService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 通知实时推送（SSE，4.5）
 * <p>EventSource 无法携带 Authorization 头，因此通过查询参数传 token，
 * 并在注册时自行校验；未携带或 token 无效时返回 401。
 */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationStreamController {

    private final NotificationStreamService streamService;

    /**
     * 订阅通知流
     *
     * @param token  JWT（查询参数）
     * @param client 客户端标识（可选，用于日志）
     * @return SSE 流
     */
    @GetMapping("/stream")
    public SseEmitter stream(
            @RequestParam(required = false) String token,
            @RequestParam(required = false, defaultValue = "web") String client,
            @AuthenticationPrincipal Long userId) {
        SseEmitter emitter = streamService.register(userId, token, client);
        if (emitter == null) {
            // SecurityConfig 放行该路径（EventSource 不带请求头），token 校验在这里兜底
            throw new com.biaofan.exception.ForbiddenException("无效的通知订阅凭证");
        }
        return emitter;
    }
}
