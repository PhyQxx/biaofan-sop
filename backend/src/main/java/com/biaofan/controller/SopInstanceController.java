package com.biaofan.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.dto.Result;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopInstance;
import com.biaofan.service.SopExecutionService;
import com.biaofan.service.SopInstanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * SOP实例控制器
 * <p>管理SOP实例的生命周期，包括查看实例列表、完成步骤、激活、结束实例等操作。
 * 与ExecutionController的区别在于：Instance更侧重被分发的SOP执行实例管理。</p>
 *
 * @RestController
 * @RequestMapping("/api/instance")
 * @RequiredArgsConstructor
 */
@RestController
@RequestMapping("/api/instance")
@RequiredArgsConstructor
public class SopInstanceController {

    private final SopInstanceService instanceService;
    private final SopExecutionService executionService;

    /**
     * 从SecurityContext获取当前登录用户ID
     */
    private Long getCurrentUserId() {
        return (Long) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    /**
     * 获取当前用户的SOP实例列表
     *
     * @param userId 当前登录用户ID
     * @param status 可选的实例状态过滤
     * @param page 页码（默认1）
     * @param pageSize 每页数量（默认20）
     * @return 实例列表
     */
    @GetMapping("/my")
    public Result<Page<SopInstance>> myInstances(
            @AuthenticationPrincipal Long userId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        return Result.ok(instanceService.getMyInstances(userId, status, page, pageSize));
    }

    /**
     * 获取指定实例详情
     * <p>返回实例、关联的 SOP、关联的执行单 ID 及其已完成步骤记录。</p>
     *
     * @param userId 当前登录用户ID
     * @param id     实例ID
     * @return 实例详情及其关联的SOP信息
     */
    @GetMapping("/{id}")
    public Result<Map<String, Object>> getInstance(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long id) {
        SopInstance inst = instanceService.getInstance(id);
        if (!inst.getExecutorId().equals(userId)) {
            return Result.fail(403, "无权访问该实例");
        }
        Sop sop = instanceService.getSopByInstanceId(id);
        com.biaofan.entity.SopExecution linked = instanceService.getLinkedExecution(userId, id);
        List<com.biaofan.entity.ExecutionStepRecord> records = linked != null
                ? executionService.getStepRecords(linked.getId()) : List.of();

        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("instance", inst);
        data.put("sop", sop);
        // 执行单 ID：上报异常、补打卡时使用
        data.put("executionId", linked != null ? linked.getId() : null);
        data.put("records", records);
        return Result.ok(data);
    }

    /**
     * 激活SOP实例
     * <p>将实例状态从待激活恢复为进行中。</p>
     *
     * @param userId 当前登录用户ID
     * @param id     实例ID
     * @return 操作结果
     */
    @PostMapping("/{id}/activate")
    public Result<Void> activate(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long id) {
        Long currentUserId = getCurrentUserId();
        SopInstance inst = instanceService.getInstance(id);
        if (!inst.getExecutorId().equals(currentUserId)) {
            return Result.fail(403, "无权操作该实例");
        }
        try {
            instanceService.activateInstance(userId, id);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(400, e.getMessage());
        }
    }

    /**
     * 逾期后补做
     * <p>把已逾期的实例恢复为可执行状态，并顺延补做期限。</p>
     *
     * @param userId 当前登录用户ID
     * @param id     实例ID
     * @return 恢复后的状态与新的截止时间
     */
    @PostMapping("/{id}/resume")
    public Result<Map<String, Object>> resume(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long id) {
        SopInstance inst = instanceService.getInstance(id);
        if (!inst.getExecutorId().equals(userId)) {
            return Result.fail(403, "无权操作该实例");
        }
        try {
            instanceService.resumeInstance(userId, id);
            SopInstance refreshed = instanceService.getInstance(id);
            Map<String, Object> data = new java.util.LinkedHashMap<>();
            data.put("status", refreshed.getStatus());
            data.put("deadline", refreshed.getPeriodEnd());
            return Result.ok(data);
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 完成指定步骤
     * <p>记录用户在实例中完成某个步骤，支持填写备注和检查数据。</p>
     *
     * @param userId     当前登录用户ID
     * @param id         实例ID
     * @param stepIndex  步骤索引（从0开始）
     * @param body       可选请求体，包含notes（备注）和checkData（检查数据）
     * @return 完成结果
     */
    @PostMapping("/{id}/steps/{stepIndex}/complete")
    public Result<Map<String, Object>> completeStep(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long id,
            @PathVariable int stepIndex,
            @RequestBody(required = false) Map<String, Object> body) {
        Long currentUserId = getCurrentUserId();
        SopInstance inst = instanceService.getInstance(id);
        if (!inst.getExecutorId().equals(currentUserId)) {
            return Result.fail(403, "无权操作该实例");
        }
        try {
            String notes = body != null && body.get("notes") != null ? body.get("notes").toString() : null;
            @SuppressWarnings("unchecked")
            Map<String, Object> checkData = body != null && body.get("checkData") != null
                    ? (Map<String, Object>) body.get("checkData") : null;
            String guidance = body != null && body.get("guidance") != null ? (String) body.get("guidance") : null;
            String imageUrl = body != null && body.get("imageUrl") != null ? (String) body.get("imageUrl") : null;
            boolean completed = instanceService.completeStep(userId, id, stepIndex, notes, checkData, guidance, imageUrl);

            return Result.ok(Map.of("completed", completed));
        } catch (RuntimeException e) {
            return Result.fail(400, e.getMessage());
        }
    }

    /**
     * 撤销实例的上一步
     * <p>删除最后一条步骤记录，currentStep 回退一步。</p>
     *
     * @param userId 当前登录用户ID
     * @param id     实例ID
     * @return 被撤销的 stepIndex
     */
    @PostMapping("/{id}/undo")
    public Result<Integer> undo(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long id) {
        Long currentUserId = getCurrentUserId();
        SopInstance inst = instanceService.getInstance(id);
        if (!inst.getExecutorId().equals(currentUserId)) {
            return Result.fail(403, "无权操作该实例");
        }
        try {
            int undone = instanceService.undoLastStep(userId, id);
            return Result.ok(undone);
        } catch (RuntimeException e) {
            return Result.fail(400, e.getMessage());
        }
    }

    /**
     * 结束实例
     * <p>标记实例为已完成状态。</p>
     *
     * @param userId 当前登录用户ID
     * @param id     实例ID
     * @return 操作结果
     */
    @PostMapping("/{id}/finish")
    public Result<Void> finish(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long id) {
        Long currentUserId = getCurrentUserId();
        SopInstance inst = instanceService.getInstance(id);
        if (!inst.getExecutorId().equals(currentUserId)) {
            return Result.fail(403, "无权操作该实例");
        }
        try {
            instanceService.finishInstance(userId, id);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(400, e.getMessage());
        }
    }
}
