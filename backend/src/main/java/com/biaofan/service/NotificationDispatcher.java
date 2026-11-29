package com.biaofan.service;

/**
 * 通知分发器接口
 * 根据用户配置的渠道（飞书/钉钉 Webhook、企业邮箱等）发送通知，
 * 受通知类型订阅过滤（triggerConfig，4.8）
 */
public interface NotificationDispatcher {

    /**
     * 旧签名：不带类型，等价于订阅全部类型
     * @param userId  用户ID
     * @param title   通知标题
     * @param content 通知内容
     */
    void dispatch(Long userId, String title, String content);

    /**
     * 按用户配置分发到第三方渠道（Webhook / 邮件）
     * @param userId  用户ID
     * @param type    通知类型（用于订阅过滤）
     * @param title   标题
     * @param content 内容
     */
    void dispatch(Long userId, String type, String title, String content);
}
