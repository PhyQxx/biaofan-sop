package com.biaofan.exception;

/**
 * 无权访问异常（映射为 HTTP 403）
 */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
