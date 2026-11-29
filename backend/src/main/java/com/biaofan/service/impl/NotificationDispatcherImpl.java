package com.biaofan.service.impl;


/**
 * 通知分发服务实现
 * - 实现 NotificationDispatcher 接口
 * - 根据通知配置决定发送渠道（站内通知/极光推送等）
 * - 异常发生时自动触发通知给 SOP 负责人
 */
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.entity.EmailConfig;
import com.biaofan.entity.SopNotificationConfig;
import com.biaofan.mapper.EmailConfigMapper;
import com.biaofan.mapper.SopNotificationConfigMapper;
import com.biaofan.service.NotificationDispatcher;
import com.biaofan.service.UrlSafetyService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;

/**
 * 通知分发器实现类
 * 异步将站内通知通过用户配置渠道发送（钉钉Webhook、企业邮件）
 * 根据平台类型构造不同格式的Webhook消息体
 *
 * @author biaofan
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationDispatcherImpl implements NotificationDispatcher {

    private final SopNotificationConfigMapper configMapper;
    private final EmailConfigMapper emailConfigMapper;
    private final HttpClient httpClient;
    private final StringRedisTemplate redisTemplate;
    private final UrlSafetyService urlSafetyService;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 分发通知到第三方渠道
     * 根据用户配置发送Webhook和/或邮件
     * @param userId 用户ID
     * @param title 通知标题
     * @param content 通知内容
     */
    @Override
    @Async("taskExecutor")
    public void dispatch(Long userId, String title, String content) {
        dispatch(userId, null, title, content);
    }

    /**
     * 按用户配置分发到第三方渠道（Webhook / 邮件）。
     * 类型订阅（4.8）：triggerConfig 为 JSON 数组（订阅的通知类型）；
     * 为空或解析失败视为订阅全部。
     */
    @Override
    @Async("taskExecutor")
    public void dispatch(Long userId, String type, String title, String content) {
        SopNotificationConfig config = configMapper.selectOne(
                new LambdaQueryWrapper<SopNotificationConfig>()
                        .eq(SopNotificationConfig::getUserId, userId)
                        .last("LIMIT 1"));

        if (config == null || !Boolean.TRUE.equals(config.getEnabled())) {
            return;
        }
        if (!isSubscribed(config.getTriggerConfig(), type)) {
            return;
        }

        sendWebhook(config, title, content);
        sendEmail(config, title, content);
    }

    /**
     * 类型订阅判断：triggerConfig 为 JSON 字符串数组；
     * 为空 / 非数组 / 空数组都视为"订阅全部"
     */
    static boolean isSubscribed(String triggerConfig, String type) {
        if (triggerConfig == null || triggerConfig.isBlank() || type == null) {
            return true;
        }
        try {
            var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(triggerConfig);
            if (!node.isArray() || node.isEmpty()) {
                return true;
            }
            for (var item : node) {
                if (type.equals(item.asText())) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    /**
     * 发送Webhook通知
     * 支持钉钉和企业微信等平台的消息格式
     */
    private void sendWebhook(SopNotificationConfig config, String title, String content) {
        if (config.getWebhookUrl() == null || config.getWebhookUrl().isBlank()) {
            return;
        }

        String urlStr = config.getWebhookUrl();
        URI uri;
        try {
            uri = URI.create(urlStr);
        } catch (IllegalArgumentException e) {
            log.warn("[Webhook] URL格式无效: {}", urlStr);
            return;
        }

        // SSRF protection：Webhook 仅允许 HTTPS，且主机不能指向内网
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !urlSafetyService.isSafeOutboundUrl(urlStr)) {
            log.warn("[Webhook] Webhook 地址不合法（需为公网 HTTPS 地址）: {}", urlStr);
            return;
        }

        // 钉钉"加签"模式的机器人需要在地址上附加时间戳与签名
        String targetUrl = urlStr;
        if ("dingtalk".equals(config.getPlatform()) && config.getSecret() != null && !config.getSecret().isBlank()) {
            targetUrl = withDingTalkSign(urlStr, config.getSecret());
        }

        try {
            Map<String, Object> body;
            String platform = config.getPlatform();

            if ("dingtalk".equals(platform)) {
                body = Map.of(
                        "msgtype", "markdown",
                        "markdown", Map.of("title", title, "text", "## " + title + "\n\n" + content)
                );
            } else {
                body = Map.of(
                        "msg_type", "interactive",
                        "card", Map.of(
                                "header", Map.of("title", Map.of("content", title, "tag", "plain_text")),
                                "elements", java.util.List.of(Map.of("tag", "markdown", "content", content))
                        )
                );
            }

            String json = objectMapper.writeValueAsString(body);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(targetUrl))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            log.info("[Webhook] platform={} status={} body={}", platform, response.statusCode(), response.body());
        } catch (Exception e) {
            log.error("[Webhook] 发送失败 userId={} error={}", config.getUserId(), e.getMessage());
            String key = "notif_retry:webhook:" + config.getUserId();
            Long retries = redisTemplate.opsForValue().increment(key);
            redisTemplate.expire(key, Duration.ofHours(1));
            if (retries != null && retries < 3) {
                log.warn("[Webhook] 发送失败 (userId={}), 第{}次重试: {}", 
                    config.getUserId(), retries, e.getMessage());
            } else {
                log.error("[Webhook] 发送失败，已达最大重试次数 userId={}", config.getUserId());
            }
        }
    }

    /**
     * 发送邮件通知
     * 使用管理后台保存的 SMTP 配置（email_config 表）构建发送器
     */
    private void sendEmail(SopNotificationConfig config, String title, String content) {
        if (config.getEmail() == null || config.getEmail().isBlank()) {
            return;
        }

        // 从数据库读取邮件配置
        EmailConfig emailConfig = emailConfigMapper.selectOne(
                new LambdaQueryWrapper<EmailConfig>().last("LIMIT 1")
        );
        if (emailConfig == null || !Boolean.TRUE.equals(emailConfig.getEnabled())) {
            log.warn("[Email] 邮件服务未配置或未启用，跳过发送");
            return;
        }
        if (emailConfig.getHost() == null || emailConfig.getHost().isBlank()) {
            log.warn("[Email] 邮件服务未配置 SMTP 主机，跳过发送");
            return;
        }

        try {
            String fromAddress = emailConfig.getFromAddress();
            if (fromAddress == null || fromAddress.isBlank()) {
                fromAddress = emailConfig.getUsername();
            }

            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(config.getEmail());
            message.setSubject("【标帆SOP】" + title);
            message.setText(content);
            buildMailSender(emailConfig).send(message);
            log.info("[Email] 发送成功 to={}", maskEmail(config.getEmail()));
        } catch (Exception e) {
            log.error("[Email] 发送失败 to={} error={}", maskEmail(config.getEmail()), e.getMessage());
            String key = "notif_retry:email:" + config.getEmail();
            Long retries = redisTemplate.opsForValue().increment(key);
            redisTemplate.expire(key, Duration.ofHours(1));
            if (retries != null && retries < 3) {
                log.warn("[Email] 发送失败 (to={}), 第{}次重试: {}", 
                    maskEmail(config.getEmail()), retries, e.getMessage());
            } else {
                log.error("[Email] 发送失败，已达最大重试次数 to={}", maskEmail(config.getEmail()));
            }
        }
    }

    /**
     * 钉钉"加签"：sign = urlencode(base64(HmacSHA256(secret, timestamp)))
     *
     * @param webhook 机器人 Webhook 地址
     * @param secret  加签密钥
     * @return 带时间戳与签名的请求地址
     */
    static String withDingTalkSign(String webhook, String secret) {
        try {
            long timestamp = System.currentTimeMillis();
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String signature = Base64.getEncoder()
                    .encodeToString(mac.doFinal(String.valueOf(timestamp).getBytes(StandardCharsets.UTF_8)));
            String encodedSign = URLEncoder.encode(signature, StandardCharsets.UTF_8);
            return webhook + (webhook.contains("?") ? "&" : "?") + "timestamp=" + timestamp + "&sign=" + encodedSign;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("钉钉签名计算失败", e);
        }
    }

    /**
     * 按后台保存的 SMTP 配置构建邮件发送器
     */
    private JavaMailSender buildMailSender(EmailConfig config) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(config.getHost());
        sender.setPort(config.getPort() != null ? config.getPort() : 587);
        sender.setUsername(config.getUsername());
        sender.setPassword(config.getPassword());
        Properties props = sender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", String.valueOf(Boolean.TRUE.equals(config.getSmtpAuth())));
        props.put("mail.smtp.starttls.enable", String.valueOf(Boolean.TRUE.equals(config.getStarttlsEnable())));
        props.put("mail.smtp.timeout", "5000");
        props.put("mail.smtp.connectiontimeout", "5000");
        return sender;
    }

    /**
     * 脱敏邮箱地址 (GDPR compliance)
     * @param email 原始邮箱
     * @return 脱敏后的邮箱，如 a***z@example.com 或 ***@example.com
     */
    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) return email;
        int atIdx = email.indexOf('@');
        String local = email.substring(0, atIdx);
        String domain = email.substring(atIdx);
        if (local.length() <= 2) return "***" + domain;
        return local.charAt(0) + "***" + local.charAt(local.length() - 1) + domain;
    }
}
