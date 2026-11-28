package com.biaofan.controller;

import com.biaofan.dto.DispatchView;
import com.biaofan.dto.Result;
import com.biaofan.entity.SopDispatch;
import com.biaofan.service.SopDispatchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SOP分发控制器
 * <p>提供SOP模板批量分发给指定用户的功能，支持一次将多个模板分发给多个执行人。</p>
 *
 * @RestController
 * @RequestMapping("/api/sop")
 * @RequiredArgsConstructor
 */
@Slf4j
@RestController
@RequestMapping("/api/sop")
@RequiredArgsConstructor
public class SopDispatchController {

    /** 一次最多派发给多少人，避免误操作造成大量通知 */
    private static final int MAX_ASSIGNEES = 100;
    /** 一次最多派发多少个 SOP */
    private static final int MAX_TEMPLATES = 20;

    private final SopDispatchService dispatchService;

    /**
     * 批量分发SOP
     * <p>将指定的SOP模板批量分发给指定的用户列表，每个用户都会收到一份独立的执行实例。</p>
     * 请求体：templateIds（SOP ID 数组）、assigneeIds（用户 ID 数组）、deadline（可选，ISO 时间，如 2026-12-31T18:00:00）
     *
     * @param userId 当前登录用户ID（分发操作人）
     * @param body   请求体
     * @return 本次创建的派发数量
     */
    @PostMapping("/batch-dispatch")
    public Result<Map<String, Object>> batchDispatch(
            @AuthenticationPrincipal Long userId,
            @RequestBody Map<String, Object> body) {
        List<Long> templateIds = toLongList(body.get("templateIds"));
        List<Long> assigneeIds = toLongList(body.get("assigneeIds"));
        if (templateIds == null || assigneeIds == null) {
            return Result.fail(400, "templateIds 和 assigneeIds 不能为空");
        }
        if (templateIds.isEmpty() || assigneeIds.isEmpty()) {
            return Result.fail(400, "templateIds 和 assigneeIds 不能为空");
        }
        if (templateIds.size() > MAX_TEMPLATES) {
            return Result.fail(400, "一次最多派发 " + MAX_TEMPLATES + " 个 SOP");
        }
        if (assigneeIds.size() > MAX_ASSIGNEES) {
            return Result.fail(400, "一次最多派发给 " + MAX_ASSIGNEES + " 人");
        }
        LocalDateTime deadline = null;
        if (body.get("deadline") != null && !body.get("deadline").toString().isBlank()) {
            try {
                deadline = LocalDateTime.parse(body.get("deadline").toString());
            } catch (DateTimeParseException e) {
                return Result.fail(400, "截止时间格式无效，应为 ISO 时间，如 2026-12-31T18:00:00");
            }
        }

        try {
            List<SopDispatch> results = dispatchService.batchDispatch(userId, templateIds, assigneeIds, deadline);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("created", results.size());
            data.put("dispatches", results);
            return Result.ok(data);
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 我发起的派发
     * <p>返回当前用户发起的所有派发记录，状态以对应执行单为准。</p>
     *
     * @param userId 当前登录用户ID
     * @return 派发记录列表
     */
    @GetMapping("/dispatches")
    public Result<List<DispatchView>> dispatches(@AuthenticationPrincipal Long userId) {
        return Result.ok(dispatchService.getMyDispatches(userId));
    }

    /**
     * 派发给我的任务
     *
     * @param userId 当前登录用户ID
     * @return 派发记录列表
     */
    @GetMapping("/dispatches/received")
    public Result<List<DispatchView>> received(@AuthenticationPrincipal Long userId) {
        return Result.ok(dispatchService.getReceivedDispatches(userId));
    }

    /** 把 JSON 数组转成 Long 列表；不是数组时返回 null */
    private static List<Long> toLongList(Object value) {
        if (!(value instanceof List<?> list)) {
            return null;
        }
        List<Long> result = new ArrayList<>();
        for (Object item : list) {
            if (item == null) continue;
            result.add(Long.parseLong(item.toString()));
        }
        return result;
    }
}
