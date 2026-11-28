package com.biaofan.controller;

import com.biaofan.dto.Result;
import com.biaofan.entity.SopApprovalRecord;
import com.biaofan.mapper.SopApprovalRecordMapper;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.SopService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/sop")
@RequiredArgsConstructor
public class SopApprovalController {

    private final SopService sopService;
    private final SopApprovalRecordMapper approvalRecordMapper;
    private final OrganizationService organizationService;

    /**
     * 提交审核
     */
    @PostMapping("/{id}/submit")
    public Result<Void> submit(@PathVariable Long id, @AuthenticationPrincipal Long userId) {
        try {
            sopService.submitForReview(id, userId);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 审核通过
     */
    @PostMapping("/{id}/approve")
    public Result<Void> approve(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId,
            @RequestBody Map<String, String> body) {
        try {
            sopService.approve(id, userId, body.get("comment"));
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 审核驳回
     */
    @PostMapping("/{id}/reject")
    public Result<Void> reject(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId,
            @RequestBody Map<String, String> body) {
        try {
            sopService.reject(id, userId, body.get("comment"));
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 获取当前组织的待审核列表（仅组织所有者/管理员可查看）
     */
    @GetMapping("/approvals/pending")
    public Result<List<SopApprovalRecord>> getPendingApprovals(
            @RequestParam Long orgId,
            @AuthenticationPrincipal Long userId) {
        if (!organizationService.isAdmin(userId, orgId)) {
            return Result.fail(403, "无权查看该组织的审核列表");
        }
        return Result.ok(approvalRecordMapper.selectList(
            new LambdaQueryWrapper<SopApprovalRecord>()
                .eq(SopApprovalRecord::getOrgId, orgId)
                .eq(SopApprovalRecord::getStatus, "pending")
        ));
    }
}
