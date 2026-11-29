package com.biaofan.controller;

import com.biaofan.dto.Result;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopAiReview;
import com.biaofan.mapper.SopMapper;
import com.biaofan.service.SopAiAssistService;
import com.biaofan.dto.ai.AiChatRequest;
import com.biaofan.dto.ai.SopAiAssistRequest;
import com.biaofan.dto.ai.SopAiCreateRequest;
import com.biaofan.service.AiRateLimitService;
import com.biaofan.service.AiService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * SOP AI 辅助接口
 * 三大功能：AI 创建 SOP / 执行指导 / 发布审核
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private final SopAiAssistService sopAiAssistService;
    private final AiService aiService;
    private final SopMapper sopMapper;
    private final AiRateLimitService aiRateLimitService;

    /**
     * AI 接口限流检查，超限返回 true
     */
    private boolean isAiRateLimited(Long userId) {
        return aiRateLimitService.isLimited(userId);
    }

    /**
     * AI 辅助创建 SOP
     * POST /api/ai/sop/generate
     *
     * Body: { goal, title?, category?, tags?, modelType? }
     * Return: { title, description, category, tags, content: [...] }
     */
    @PostMapping("/sop/generate")
    public Result<String> generateSop(@AuthenticationPrincipal Long userId,
                                     @Valid @RequestBody SopAiCreateRequest request) {
        if (isAiRateLimited(userId)) {
            return Result.fail(429, "AI 请求过于频繁，请稍后再试");
        }
        String sopJson = sopAiAssistService.generateSop(userId, request);
        return Result.ok(sopJson);
    }

    /**
     * AI 执行指导
     * POST /api/ai/sop/execute/guidance
     *
     * Body: { stepTitle, stepDescription, stepIndex, totalSteps, checkData?, notes?, modelType? }
     * Return: AI 指导文本
     */
    @PostMapping("/sop/execute/guidance")
    public Result<String> getExecuteGuidance(@AuthenticationPrincipal Long userId,
                                              @Valid @RequestBody SopAiAssistRequest request) {
        if (isAiRateLimited(userId)) {
            return Result.fail(429, "AI 请求过于频繁，请稍后再试");
        }
        String guidance = sopAiAssistService.getExecuteGuidance(userId, request);
        return Result.ok(guidance);
    }

    /**
     * AI 执行指导流式版（4.5）
     * POST /api/ai/sop/execute/guidance/stream → SSE 事件流：delta / done / error
     *
     * Body: { stepTitle, stepDescription, stepIndex, totalSteps, checkData?, notes?, modelType? }
     */
    @PostMapping("/sop/execute/guidance/stream")
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter executeGuidanceStream(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody SopAiAssistRequest request) {
        if (isAiRateLimited(userId)) {
            throw new com.biaofan.exception.ForbiddenException("AI 请求过于频繁，请稍后再试");
        }
        org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter =
                new org.springframework.web.servlet.mvc.method.annotation.SseEmitter(0L);
        sopAiAssistService.getExecuteGuidanceStream(userId, request, emitter);
        return emitter;
    }

    /**
     * AI 发布审核
     * POST /api/ai/sop/review
     *
     * Body: { sopId }
     * Return: { verdict, issues, suggestions, score, rawResponse }
     */
    @PostMapping("/sop/review")
    public Result<SopAiReview> reviewSop(@AuthenticationPrincipal Long userId,
                                         @Valid @RequestBody SopAiReviewRequest request) {
        Sop sop = sopMapper.selectById(request.getSopId());
        if (sop == null) {
            return Result.fail(404, "SOP 不存在");
        }
        if (!sop.getUserId().equals(userId)) {
            return Result.fail(403, "无权操作");
        }
        SopAiReview review = sopAiAssistService.reviewSop(
                userId, sop.getId(), sop.getContent(), sop.getVersion());
        return Result.ok(review);
    }

    /**
     * AI 步骤智能补全
     * POST /api/ai/sop/predict-next
     *
     * Body: { title, existingStepsJson }
     */
    @PostMapping("/sop/predict-next")
    public Result<String> predictNextSteps(@AuthenticationPrincipal Long userId,
                                            @Valid @RequestBody PredictNextRequest request) {
        if (isAiRateLimited(userId)) {
            return Result.fail(429, "AI 请求过于频繁，请稍后再试");
        }
        String stepsJson = sopAiAssistService.predictNextSteps(userId, request.getTitle(), request.getExistingStepsJson());
        return Result.ok(stepsJson);
    }

    /**
     * 组织级智能 Q&A（仅组织成员可用）
     * POST /api/ai/org/qa
     */
    @PostMapping("/org/qa")
    public Result<String> getOrgQa(@AuthenticationPrincipal Long userId,
                                   @Valid @RequestBody OrgQaRequest request) {
        if (isAiRateLimited(userId)) {
            return Result.fail(429, "AI 请求过于频繁，请稍后再试");
        }
        if (request.getOrgId() == null) {
            return Result.fail(400, "orgId 不能为空");
        }
        try {
            String reply = sopAiAssistService.getOrgQa(userId, request.getOrgId(), request.getQuestion());
            return Result.ok(reply);
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 通用 AI 对话（自由对话）
     * POST /api/ai/chat
     */
    @PostMapping("/chat")
    public Result<String> chat(@AuthenticationPrincipal Long userId,
                               @Valid @RequestBody AiChatRequest request) {
        if (isAiRateLimited(userId)) {
            return Result.fail(429, "AI 请求过于频繁，请稍后再试");
        }
        String reply = aiService.chat(userId, request);
        return Result.ok(reply);
    }

    /**
     * 通用 AI 对话流式版（4.5）
     * POST /api/ai/chat/stream → SSE 事件流：delta（增量）/ done（完整内容）/ error
     */
    @PostMapping("/chat/stream")
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter chatStream(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody AiChatRequest request) {
        if (isAiRateLimited(userId)) {
            throw new com.biaofan.exception.ForbiddenException("AI 请求过于频繁，请稍后再试");
        }
        org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter =
                new org.springframework.web.servlet.mvc.method.annotation.SseEmitter(0L);
        aiService.chatStream(userId, request, emitter);
        return emitter;
    }

    /**
     * 组织级智能 Q&A 流式版（4.5，仅组织成员）
     * POST /api/ai/org/qa/stream → SSE 事件流：delta / done / error
     */
    @PostMapping("/org/qa/stream")
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter orgQaStream(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody OrgQaRequest request) {
        if (isAiRateLimited(userId)) {
            throw new com.biaofan.exception.ForbiddenException("AI 请求过于频繁，请稍后再试");
        }
        if (request.getOrgId() == null) {
            throw new RuntimeException("orgId 不能为空");
        }
        org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter =
                new org.springframework.web.servlet.mvc.method.annotation.SseEmitter(0L);
        sopAiAssistService.getOrgQaStream(userId, request.getOrgId(), request.getQuestion(), emitter);
        return emitter;
    }

    /**
     * 文档/图片转 SOP
     */
    @PostMapping("/sop/parse-document")
    public Result<String> parseDocument(@AuthenticationPrincipal Long userId,
                                        @RequestBody Map<String, String> body) {
        if (isAiRateLimited(userId)) {
            return Result.fail(429, "AI 请求过于频繁，请稍后再试");
        }
        String fileUrl = body.get("fileUrl");
        if (fileUrl == null || fileUrl.isBlank()) {
            return Result.fail(400, "fileUrl 不能为空");
        }
        String sopJson = sopAiAssistService.parseDocumentToSop(userId, fileUrl);
        return Result.ok(sopJson);
    }

    // ==================== 请求 DTO ====================

    @lombok.Data
    public static class SopAiReviewRequest {
        private Long sopId;
    }

    @lombok.Data
    public static class PredictNextRequest {
        private String title;
        private String existingStepsJson;
    }

    @lombok.Data
    public static class OrgQaRequest {
        private Long orgId;
        private String question;
    }
}
