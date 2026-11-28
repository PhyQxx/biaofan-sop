package com.biaofan.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * AI 接口限流
 * 每个用户每分钟最多调用 AI 接口 10 次（按分钟计的键与 AiServiceImpl 中按小时计的对话配额使用不同的键）
 */
@Service
@RequiredArgsConstructor
public class AiRateLimitService {

    private static final String RATE_PREFIX = "ai_rate:";
    private static final int RATE_LIMIT = 10;
    private static final Duration RATE_WINDOW = Duration.ofMinutes(1);

    private final StringRedisTemplate redisTemplate;

    /**
     * 是否已超限，未超限时计数加一
     */
    public boolean isLimited(Long userId) {
        String key = RATE_PREFIX + userId;
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1) {
            redisTemplate.expire(key, RATE_WINDOW);
        }
        return count != null && count > RATE_LIMIT;
    }
}
