package com.biaofan.exception;

/**
 * 业务校验失败（参数不合法 / 状态不满足）。
 * 与 RuntimeException 不同：消息会以 400 状态透传给前端展示，而不是被兜底成"系统错误"。
 */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}
