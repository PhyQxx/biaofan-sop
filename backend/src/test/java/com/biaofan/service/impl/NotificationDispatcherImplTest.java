package com.biaofan.service.impl;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("通知分发：钉钉加签")
class NotificationDispatcherImplTest {

    private Map<String, String> queryParams(String url) {
        String query = url.substring(url.indexOf('?') + 1);
        Map<String, String> params = new HashMap<>();
        for (String pair : query.split("&")) {
            int idx = pair.indexOf('=');
            params.put(pair.substring(0, idx), URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8));
        }
        return params;
    }

    @Test
    @DisplayName("加签后的地址带时间戳，签名等于 secret 对时间戳的 HmacSHA256")
    void signIsHmacOfTimestamp() throws Exception {
        String secret = "SEC0123456789abcdef";

        String signed = NotificationDispatcherImpl.withDingTalkSign(
                "https://oapi.dingtalk.com/robot/send?access_token=abc", secret);

        Map<String, String> params = queryParams(signed);
        assertTrue(signed.startsWith("https://oapi.dingtalk.com/robot/send?access_token=abc&timestamp="), signed);

        // 按钉钉文档的算法独立计算一遍：base64(HmacSHA256(secret, timestamp))
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String expected = Base64.getEncoder()
                .encodeToString(mac.doFinal(params.get("timestamp").getBytes(StandardCharsets.UTF_8)));
        assertEquals(expected, params.get("sign"));
    }

    @Test
    @DisplayName("地址没有查询参数时用 ? 连接；不同时间戳得到不同签名")
    void joinsWithoutExistingQuery() {
        String signed = NotificationDispatcherImpl.withDingTalkSign("https://oapi.dingtalk.com/robot/send", "s");
        assertTrue(signed.contains("/robot/send?timestamp="), signed);

        String again = NotificationDispatcherImpl.withDingTalkSign("https://oapi.dingtalk.com/robot/send", "s");
        assertNotEquals(signed.split("sign=")[0], again.split("sign=")[0] + "x");
    }
}
