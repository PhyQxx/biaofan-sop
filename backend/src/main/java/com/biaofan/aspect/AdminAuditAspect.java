package com.biaofan.aspect;

import com.biaofan.entity.AdminAuditLog;
import com.biaofan.mapper.AdminAuditLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.servlet.HandlerMapping;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 管理员操作审计切面（4.8）
 * <p>拦截所有 Admin 前缀控制器的写操作（POST / PUT / DELETE），把操作人、动作、目标与来源 IP 写入审计日志。
 * 审计写入失败只记日志，不影响业务请求。
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class AdminAuditAspect {

    private final AdminAuditLogMapper auditLogMapper;

    /** Admin 前缀控制器里的所有写方法 */
    @Pointcut("execution(* com.biaofan.controller.Admin*Controller.*(..)) && "
            + "(@annotation(org.springframework.web.bind.annotation.PostMapping) "
            + "|| @annotation(org.springframework.web.bind.annotation.PutMapping) "
            + "|| @annotation(org.springframework.web.bind.annotation.DeleteMapping))")
    public void adminWriteOperation() {
    }

    @AfterReturning("adminWriteOperation()")
    public void audit(JoinPoint joinPoint) {
        try {
            Object principal = SecurityContextHolder.getContext().getAuthentication() == null
                    ? null : SecurityContextHolder.getContext().getAuthentication().getPrincipal();
            if (!(principal instanceof Long adminId)) {
                return;
            }
            HttpServletRequest request = (HttpServletRequest) RequestContextHolder
                    .getRequestAttributes() == null ? null
                    : ((org.springframework.web.context.request.ServletRequestAttributes)
                            RequestContextHolder.getRequestAttributes()).getRequest();

            String action = joinPoint.getSignature().toShortString();
            // 目标类型取控制器名（去掉 Controller 后缀），如 AdminUserController -> User
            String controller = joinPoint.getSignature().getDeclaringType().getSimpleName()
                    .replace("Controller", "").replace("Admin", "");
            Long targetId = extractTargetId(request);

            AdminAuditLog entry = new AdminAuditLog();
            entry.setAdminId(adminId);
            entry.setAction(action);
            entry.setTargetType(controller.isBlank() ? "unknown" : controller);
            entry.setTargetId(targetId);
            entry.setDetails(summarizeArgs(joinPoint.getArgs()));
            entry.setIp(request != null ? clientIp(request) : null);
            entry.setCreatedAt(LocalDateTime.now());
            auditLogMapper.insert(entry);
        } catch (Exception e) {
            log.error("[Audit] 审计日志写入失败: {}", e.getMessage());
        }
    }

    /** 路径变量中的 id（@PathVariable Long id 等） */
    private Long extractTargetId(HttpServletRequest request) {
        if (request == null) return null;
        Object vars = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars instanceof Map<?, ?> map && map.get("id") != null) {
            try {
                return Long.parseLong(map.get("id").toString());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    /** 请求参数摘要（截断，避免写超长内容） */
    private String summarizeArgs(Object[] args) {
        StringBuilder sb = new StringBuilder();
        for (Object arg : args) {
            if (arg == null || arg instanceof HttpServletRequest
                    || arg instanceof org.springframework.web.servlet.mvc.method.annotation.SseEmitter
                    || arg instanceof org.springframework.web.multipart.MultipartFile) {
                continue;
            }
            if (sb.length() > 0) sb.append(", ");
            String text = String.valueOf(arg);
            sb.append(text.length() > 120 ? text.substring(0, 120) + "…" : text);
            if (sb.length() > 500) break;
        }
        return sb.length() > 500 ? sb.substring(0, 500) : sb.toString();
    }

    private String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
