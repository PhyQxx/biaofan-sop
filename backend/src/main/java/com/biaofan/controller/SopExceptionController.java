package com.biaofan.controller;

import com.biaofan.dto.Result;
import com.biaofan.entity.SopException;
import com.biaofan.service.AiRateLimitService;
import com.biaofan.service.SopAiAssistService;
import com.biaofan.service.SopExceptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * SOP异常控制器
 * <p>提供SOP执行过程中异常的上报、查询、标记处理等功能。</p>
 *
 * @RestController
 * @RequestMapping("/api/sop/exceptions")
 * @RequiredArgsConstructor
 */
@RestController
@RequestMapping("/api/sop/exceptions")
@RequiredArgsConstructor
public class SopExceptionController {

    private final SopExceptionService exceptionService;
    private final SopAiAssistService aiAssistService;
    private final AiRateLimitService aiRateLimitService;

    /**
     * 上报执行异常
     * <p>用户在执行SOP过程中遇到问题时调用，记录异常类型和描述。</p>
     *
     * @param executionId 执行记录ID
     * @param userId      当前登录用户ID
     * @param body        请求体，包含type（异常类型）和description（描述）
     * @return 创建的异常记录
     */
    /** 上报执行异常 */
    @PostMapping("/{executionId}/report")
    public Result<SopException> report(
            @PathVariable Long executionId,
            @AuthenticationPrincipal Long userId,
            @RequestBody(required = false) Map<String, Object> body) {
        try {
            String type = body != null && body.get("type") != null ? body.get("type").toString() : null;
            String description = body != null && body.get("description") != null ? body.get("description").toString() : null;
            Integer stepIndex = body != null && body.get("stepIndex") instanceof Number n ? n.intValue() : null;
            List<String> imageUrls = new ArrayList<>();
            if (body != null && body.get("imageUrls") instanceof List<?> list) {
                list.forEach(item -> { if (item != null) imageUrls.add(item.toString()); });
            } else if (body != null && body.get("photoUrls") instanceof List<?> list) {
                list.forEach(item -> { if (item != null) imageUrls.add(item.toString()); });
            } else if (body != null && body.get("photoUrl") != null) {
                for (String url : body.get("photoUrl").toString().split(",")) {
                    if (!url.isBlank()) imageUrls.add(url.trim());
                }
            }
            SopException ex = exceptionService.reportException(userId, executionId, type, description, stepIndex, imageUrls);
            return Result.ok(ex);
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 获取当前用户的异常记录列表
     * <p>可按状态（pending/resolved）过滤，返回当前用户上报的异常。</p>
     *
     * @param status 可选的异常状态过滤
     * @param userId 当前登录用户ID
     * @return 异常记录列表
     */
    /** 异常记录列表 - H-05: 增加 userId 过滤 */
    @GetMapping
    public Result<List<SopException>> list(
            @RequestParam(required = false) String status,
            @AuthenticationPrincipal Long userId) {
        return Result.ok(exceptionService.getExceptionsByUser(userId, status));
    }

    /**
     * 获取当前用户可处理的异常（SOP 由其创建，或所在组织由其担任管理员）
     *
     * @param status 可选的异常状态过滤（pending/resolved）
     * @param userId 当前登录用户ID
     * @return 异常视图列表（含 SOP 标题与人员昵称）
     */
    @GetMapping("/manage")
    public Result<List<com.biaofan.dto.ExceptionView>> manageable(
            @RequestParam(required = false) String status,
            @AuthenticationPrincipal Long userId) {
        return Result.ok(exceptionService.getManageableExceptions(userId, status));
    }

    /**
     * 标记异常已处理
     * <p>SOP 创建者、所在组织管理员或平台管理员可操作，需填写处理说明。</p>
     *
     * @param id     异常记录ID
     * @param userId 当前登录用户ID
     * @param body   请求体，包含resolution（处理说明）
     * @return 操作结果
     */
    @PutMapping("/{id}/resolve")
    public Result<Void> resolve(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId,
            @RequestBody(required = false) Map<String, String> body) {
        try {
            String resolution = body != null ? body.get("resolution") : null;
            exceptionService.resolve(id, userId, resolution);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 获取 AI 诊断结果（上报人、执行人或可处理人可调用）
     */
    @PostMapping("/{id}/diagnose")
    public Result<String> diagnose(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId) {
        if (aiRateLimitService.isLimited(userId)) {
            return Result.fail(429, "AI 请求过于频繁，请稍后再试");
        }
        try {
            return Result.ok(aiAssistService.diagnoseException(userId, id));
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }
}
