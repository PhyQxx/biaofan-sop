package com.biaofan.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * 服务端外链地址安全校验
 * 用户可配置的地址（Webhook、AI 接口地址等）在服务端发起请求前必须经过校验，防止被用来访问内网（SSRF）
 */
@Slf4j
@Service
public class UrlSafetyService {

    /**
     * 地址是否允许由服务端发起请求：http/https，且主机名不能指向内网、本机或链路本地地址
     */
    public boolean isSafeOutboundUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException e) {
            return false;
        }
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            return false;
        }
        String host = uri.getHost();
        if (host == null) {
            return false;
        }
        return !isInternalHost(host);
    }

    /**
     * 主机名是否指向内网
     * 先按字面量判断，再解析 DNS 并逐个检查解析出的地址，任意一个落在内网即视为内网
     */
    public boolean isInternalHost(String host) {
        if (host == null) {
            return true;
        }
        String lower = host.toLowerCase();
        // IPv6 字面量带方括号
        if (lower.startsWith("[") && lower.endsWith("]")) {
            lower = lower.substring(1, lower.length() - 1);
        }
        if (lower.equals("localhost") || lower.endsWith(".localhost") || lower.endsWith(".local")
                || lower.endsWith(".internal") || lower.endsWith(".private")) {
            return true;
        }

        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(lower);
        } catch (UnknownHostException e) {
            // 解析失败按不安全处理
            return true;
        }
        for (InetAddress address : addresses) {
            if (isInternalAddress(address)) {
                log.warn("[UrlSafety] 主机 {} 解析到内网地址 {}", host, address.getHostAddress());
                return true;
            }
        }
        return false;
    }

    /**
     * 地址是否属于内网或保留地址
     * 覆盖：未指定地址、回环、链路本地、站点本地（10/8、172.16/12、192.168/16）、组播、
     * 运营商级 NAT（100.64/10）、IPv6 唯一本地地址（fc00::/7）
     */
    private boolean isInternalAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            return first == 100 && second >= 64 && second <= 127;
        }
        if (bytes.length == 16) {
            return (bytes[0] & 0xfe) == 0xfc;
        }
        return true;
    }
}
