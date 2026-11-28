package com.biaofan.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("外链地址安全校验")
class UrlSafetyServiceTest {

    private final UrlSafetyService service = new UrlSafetyService();

    @ParameterizedTest
    @DisplayName("公网地址允许访问")
    @ValueSource(strings = {
            "https://api.deepseek.com/chat/completions",
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            "http://8.8.8.8/v1",
            "https://oapi.dingtalk.com/robot/send?access_token=abc"
    })
    void allowsPublicUrls(String url) {
        assertTrue(service.isSafeOutboundUrl(url), url);
    }

    @ParameterizedTest
    @DisplayName("内网、本机、云元数据等地址被拒绝")
    @ValueSource(strings = {
            "http://127.0.0.1:8080/",
            "http://localhost:11434/v1",
            "http://10.0.0.5/",
            "http://192.168.1.10/",
            "http://172.16.0.1/",
            "http://172.31.255.254/",
            "http://169.254.169.254/latest/meta-data/",
            "http://0.0.0.0/",
            "http://100.64.0.1/",
            "http://[::1]/",
            "http://[fc00::1]/",
            // 变形写法的回环地址
            "http://2130706433/",
            "http://0x7f.1/",
            // 内网域名后缀
            "http://db.internal/",
            "http://printer.local/",
            // 非法协议
            "ftp://8.8.8.8/",
            "file:///etc/passwd",
            "gopher://8.8.8.8/"
    })
    void rejectsInternalOrUnsafeUrls(String url) {
        assertFalse(service.isSafeOutboundUrl(url), url);
    }

    @Test
    @DisplayName("空值与格式错误的地址被拒绝")
    void rejectsEmptyOrMalformed() {
        assertFalse(service.isSafeOutboundUrl(null));
        assertFalse(service.isSafeOutboundUrl(""));
        assertFalse(service.isSafeOutboundUrl("not a url"));
        assertFalse(service.isSafeOutboundUrl("https://"));
    }
}
