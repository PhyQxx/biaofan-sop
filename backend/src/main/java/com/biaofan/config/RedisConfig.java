package com.biaofan.config;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.entity.AiModelConfig;
import com.biaofan.entity.MarketplaceTemplate;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Redis 配置类
 * <p>配置 StringRedisTemplate Bean，用于 Redis 字符串类型操作
 * <p>配置 RedisCacheManager，支持 @Cacheable 注解实现热点数据缓存
 *
 * @author biaofan
 * @see StringRedisTemplate
 * @see RedisConnectionFactory
 * @see RedisCacheManager
 */
@Configuration
@EnableCaching
public class RedisConfig {

    /**
     * 注册 StringRedisTemplate Bean
     * <p>基于 RedisConnectionFactory 创建，用于字符串的存取操作
     *
     * @param connectionFactory Redis 连接工厂，由 Spring 自动注入
     * @return StringRedisTemplate 实例
     */
    @Bean
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }

    /**
     * 注册 RedisCacheManager Bean
     * <p>配置各缓存的名称、过期时间与值类型：
     * - aiConfig: AI配置缓存，默认1小时
     * - marketplaceTemplates: 模板市场缓存，默认5分钟
     * - gamificationProfile: 用户积分化档案缓存，默认5分钟
     * <p>缓存值按各缓存登记的类型做 JSON 序列化，不写入多态类型信息（不启用 default typing），
     * 因此不存在反序列化任意类的风险。新增缓存时需要在 {@link #cacheConfigurations()} 中登记其类型。
     *
     * @param factory Redis 连接工厂
     * @return RedisCacheManager 实例
     */
    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory factory) {
        ObjectMapper jsonMapper = cacheObjectMapper();
        // 未登记类型的缓存统一按普通 JSON 对象 / 数组读取
        RedisCacheConfiguration defaultConfig = cacheConfig(Duration.ofMinutes(10),
                new Jackson2JsonRedisSerializer<>(jsonMapper, Object.class));

        return RedisCacheManager.builder(factory)
                .cacheDefaults(defaultConfig)
                .withInitialCacheConfigurations(cacheConfigurations())
                .build();
    }

    /**
     * 各缓存的序列化配置
     */
    static Map<String, RedisCacheConfiguration> cacheConfigurations() {
        ObjectMapper jsonMapper = cacheObjectMapper();
        Map<String, RedisCacheConfiguration> cacheConfigs = new HashMap<>();
        cacheConfigs.put("aiConfig", cacheConfig(Duration.ofHours(1),
                new Jackson2JsonRedisSerializer<>(jsonMapper, AiModelConfig.class)));
        cacheConfigs.put("marketplaceTemplates", cacheConfig(Duration.ofMinutes(5),
                new Jackson2JsonRedisSerializer<>(jsonMapper,
                        jsonMapper.getTypeFactory().constructParametricType(Page.class, MarketplaceTemplate.class))));
        cacheConfigs.put("gamificationProfile", cacheConfig(Duration.ofMinutes(5),
                new Jackson2JsonRedisSerializer<>(jsonMapper, Object.class)));
        return cacheConfigs;
    }

    private static RedisCacheConfiguration cacheConfig(Duration ttl, Jackson2JsonRedisSerializer<?> valueSerializer) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(ttl)
                // 使用新的键前缀：旧缓存条目带有类型信息，与新格式不兼容，让其自然过期
                .computePrefixWith(name -> "bf:v2:" + name + "::")
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(valueSerializer));
    }

    /**
     * 缓存序列化使用的 ObjectMapper（不含多态类型信息）
     */
    static ObjectMapper cacheObjectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                // 读取时容忍 JSON 中多出的字段
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }
}
