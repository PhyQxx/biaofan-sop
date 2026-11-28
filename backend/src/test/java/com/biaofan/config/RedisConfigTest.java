package com.biaofan.config;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.entity.AiModelConfig;
import com.biaofan.entity.MarketplaceTemplate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Redis 缓存序列化：按登记类型读写，不带多态类型信息")
class RedisConfigTest {

    @SuppressWarnings("unchecked")
    private RedisSerializationContext.SerializationPair<Object> pair(String cacheName) {
        return (RedisSerializationContext.SerializationPair<Object>)
                RedisConfig.cacheConfigurations().get(cacheName).getValueSerializationPair();
    }

    @SuppressWarnings("unchecked")
    private <T> T roundTrip(String cacheName, T value) {
        RedisSerializationContext.SerializationPair<Object> pair = pair(cacheName);
        return (T) pair.read(pair.write(value));
    }

    private String jsonOf(String cacheName, Object value) {
        ByteBuffer buffer = pair(cacheName).write(value);
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private Object read(String cacheName, String json) {
        return pair(cacheName).read(ByteBuffer.wrap(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("aiConfig：AI 配置可往返，API Key 不会因序列化丢失")
    void aiConfigRoundTripKeepsApiKey() {
        AiModelConfig config = new AiModelConfig();
        config.setId(3L);
        config.setModelType("glm");
        config.setModelName("glm-4-flash");
        config.setApiKey("sk-secret");
        config.setEnabled(true);

        AiModelConfig restored = roundTrip("aiConfig", config);

        assertEquals(3L, restored.getId());
        assertEquals("glm", restored.getModelType());
        assertEquals("sk-secret", restored.getApiKey());
    }

    @Test
    @DisplayName("marketplaceTemplates：MyBatis-Plus 分页对象可往返")
    void pageRoundTrip() {
        MarketplaceTemplate template = new MarketplaceTemplate();
        template.setId(11L);
        template.setTitle("日报流程");
        template.setAvgRating(new BigDecimal("4.50"));
        template.setCreatedAt(LocalDateTime.of(2026, 11, 1, 10, 0));
        Page<MarketplaceTemplate> page = new Page<>(2, 5);
        page.setTotal(21);
        page.setRecords(new ArrayList<>(List.of(template)));

        Page<MarketplaceTemplate> restored = roundTrip("marketplaceTemplates", page);

        assertEquals(21, restored.getTotal());
        assertEquals(2, restored.getCurrent());
        assertEquals(1, restored.getRecords().size());
        assertEquals("日报流程", restored.getRecords().get(0).getTitle());
        assertEquals(new BigDecimal("4.50"), restored.getRecords().get(0).getAvgRating());
    }

    @Test
    @DisplayName("gamificationProfile：嵌套 Map / List 结构可往返")
    void nestedMapRoundTrip() {
        Map<String, Object> badge = new LinkedHashMap<>(Map.of("name", "新手", "unlocked", true));
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("level", 3);
        profile.put("expProgress", 40L);
        profile.put("badges", new ArrayList<>(List.of(badge)));
        profile.put("recentHistory", List.of(Map.of("amount", 5)).stream().toList());

        Map<?, ?> restored = roundTrip("gamificationProfile", profile);

        assertEquals(3, restored.get("level"));
        List<?> badges = assertInstanceOf(List.class, restored.get("badges"));
        assertEquals("新手", assertInstanceOf(Map.class, badges.get(0)).get("name"));
        assertInstanceOf(List.class, restored.get("recentHistory"));
    }

    @Test
    @DisplayName("写入的 JSON 不包含类型信息")
    void jsonHasNoTypeInfo() {
        AiModelConfig config = new AiModelConfig();
        config.setModelType("glm");

        String json = jsonOf("aiConfig", config);

        assertTrue(!json.contains("@class"), json);
        assertTrue(!json.contains("com.biaofan"), json);
    }

    @Test
    @DisplayName("带类型信息的恶意载荷只会被当作普通字段忽略，不会实例化任意类")
    void maliciousPayloadCannotInstantiateArbitraryTypes() {
        AiModelConfig restored = assertInstanceOf(AiModelConfig.class,
                read("aiConfig", "{\"@class\":\"javax.naming.InitialContext\",\"modelType\":\"glm\"}"));
        // 只按登记的类型读取，@class 被当作未知字段忽略
        assertEquals("glm", restored.getModelType());

        assertInstanceOf(List.class, read("gamificationProfile", "[\"javax.naming.InitialContext\",{}]"));
    }

    @Test
    @DisplayName("各缓存的过期时间符合预期")
    void cacheTtls() {
        assertEquals(Duration.ofHours(1), RedisConfig.cacheConfigurations().get("aiConfig").getTtl());
        assertEquals(Duration.ofMinutes(5), RedisConfig.cacheConfigurations().get("marketplaceTemplates").getTtl());
        assertEquals(Duration.ofMinutes(5), RedisConfig.cacheConfigurations().get("gamificationProfile").getTtl());
    }

    @Test
    @DisplayName("登记类型为 Object 的缓存按普通 JSON 对象读写")
    void plainJsonForObjectCache() {
        assertEquals(Map.of("k", "v"), roundTrip("gamificationProfile", Map.of("k", "v")));
    }
}
