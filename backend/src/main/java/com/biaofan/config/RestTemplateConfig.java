package com.biaofan.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.time.Duration;

/**
 * 对外 HTTP 客户端配置（AI 接口调用、Webhook）
 */
@Configuration
public class RestTemplateConfig {

    @Value("${ai.model.connect-timeout-ms:10000}")
    private int connectTimeoutMs;

    @Value("${ai.model.read-timeout-ms:60000}")
    private int readTimeoutMs;

    @Bean
    public RestTemplate restTemplate(RestTemplateBuilder builder) {
        return builder
                .requestFactory(() -> {
                    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
                        @Override
                        protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
                            super.prepareConnection(connection, httpMethod);
                            // 不跟随重定向，避免已通过校验的公网地址经 3xx 跳转到内网
                            connection.setInstanceFollowRedirects(false);
                        }
                    };
                    factory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
                    factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
                    return factory;
                })
                .build();
    }
}
