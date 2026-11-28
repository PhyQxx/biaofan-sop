package com.biaofan.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.dto.Result;
import com.biaofan.entity.ExecutionStepRecord;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopExecution;
import com.biaofan.service.SopExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SOP执行层 - 移动端路径别名控制器
 * 将 /api/sop/executions/* 映射到实际 /api/execution/* 路径
 */
@RestController
@RequestMapping("/api/sop/executions")
@RequiredArgsConstructor
public class SopExecutionController {

    private final SopExecutionService executionService;

    /**
     * GET /api/sop/executions/my?executorId=X
     * 转发到: GET /api/execution/my?executorId=X
     */
    @GetMapping("/my")
    public Result<Page<SopExecution>> myExecutions(
            @RequestParam(required = false) String status,
            @AuthenticationPrincipal Long userId,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        if (userId == null) {
            return Result.fail(401, "未登录");
        }
        Page<SopExecution> result = executionService.getMyExecutions(userId, status, page, pageSize);
        return Result.ok(result);
    }

    /**
     * POST /api/sop/executions/:sopId/start
     * 转发到: POST /api/execution/start/:sopId
     */
    @PostMapping("/{sopId}/start")
    public Result<SopExecution> start(
            @PathVariable Long sopId,
            @AuthenticationPrincipal Long userId) {
        if (userId == null) {
            return Result.fail(401, "未登录");
        }
        try {
            SopExecution e = executionService.startExecution(userId, sopId);
            return Result.ok(e);
        } catch (RuntimeException ex) {
            return Result.fail(ex, 400);
        }
    }

    /**
     * POST /api/sop/executions/:execId/steps/:stepIndex/complete
     * 转发到: POST /api/execution/:execId/step/:stepIndex
     */
    @PostMapping("/{execId}/activate")
    public Result<Void> activate(
            @PathVariable Long execId,
            @AuthenticationPrincipal Long userId) {
        if (userId == null) {
            return Result.fail(401, "未登录");
        }
        try {
            executionService.activateExecution(userId, execId);
            return Result.ok();
        } catch (RuntimeException ex) {
            return Result.fail(ex, 400);
        }
    }

    @PostMapping("/{execId}/steps/{stepIndex}/complete")
    public Result<Map<String, Object>> completeStep(
            @PathVariable Long execId,
            @PathVariable int stepIndex,
            @RequestBody(required = false) Map<String, Object> body,
            @AuthenticationPrincipal Long userId) {
        if (userId == null) {
            return Result.fail(401, "未登录");
        }
        try {
            String notes = body != null && body.get("notes") != null ? (String) body.get("notes") : "";
            @SuppressWarnings("unchecked")
            Map<String, Object> checkData = body != null && body.get("checkData") != null
                ? (Map<String, Object>) body.get("checkData") : null;
            String guidance = body != null && body.get("guidance") != null ? (String) body.get("guidance") : null;
            String imageUrl = body != null && body.get("imageUrl") != null ? (String) body.get("imageUrl") : null;
            boolean completed = executionService.completeStep(userId, execId, stepIndex, notes, checkData, guidance, imageUrl);
            return Result.ok(Map.of("completed", completed, "currentStep", stepIndex >= executionService.getStepCount(execId) ? stepIndex : stepIndex + 1));
        } catch (RuntimeException ex) {
            return Result.fail(ex, 400);
        }
    }

    /**
     * GET /api/sop/executions/:execId
     * 执行单详情（移动端用）：返回 execution、sop（含步骤内容）、records（已完成步骤记录）
     */
    @GetMapping("/{execId}")
    public Result<Map<String, Object>> detail(
            @PathVariable Long execId,
            @AuthenticationPrincipal Long userId) {
        try {
            SopExecution exec = executionService.getExecution(execId);
            // 仅执行人本人可查看
            if (!exec.getExecutorId().equals(userId)) {
                return Result.fail(403, "无权访问该执行记录");
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("execution", exec);
            data.put("sop", executionService.getExecutionSop(execId));
            data.put("records", executionService.getStepRecords(execId));
            return Result.ok(data);
        } catch (RuntimeException ex) {
            return Result.fail(ex, 404);
        }
    }

    /**
     * POST /api/sop/executions/:execId/finish
     * 结束执行，规则同 POST /api/execution/:execId/finish
     */
    @PostMapping("/{execId}/finish")
    public Result<Void> finish(
            @PathVariable Long execId,
            @AuthenticationPrincipal Long userId) {
        try {
            executionService.finishExecution(userId, execId);
            return Result.ok();
        } catch (RuntimeException ex) {
            return Result.fail(ex, 400);
        }
    }

    /**
     * GET /api/sop/executions/:execId/record
     * 转发到: GET /api/execution/:execId/records
     */
    @GetMapping("/{execId}/record")
    public Result<List<ExecutionStepRecord>> getRecords(
            @PathVariable Long execId,
            @AuthenticationPrincipal Long userId) {
        if (userId == null) {
            return Result.fail(401, "未登录");
        }
        try {
            SopExecution exec = executionService.getExecution(execId);
            // 仅执行人本人可查看步骤记录
            if (!exec.getExecutorId().equals(userId)) {
                return Result.fail(403, "无权访问该执行记录");
            }
            return Result.ok(executionService.getStepRecords(execId));
        } catch (RuntimeException ex) {
            return Result.fail(ex, 404);
        }
    }
}
