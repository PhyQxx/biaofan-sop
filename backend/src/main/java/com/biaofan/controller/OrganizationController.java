package com.biaofan.controller;

import com.biaofan.dto.Result;
import com.biaofan.entity.Organization;
import com.biaofan.service.OrganizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/organizations")
@RequiredArgsConstructor
public class OrganizationController {

    private final OrganizationService organizationService;

    @GetMapping("/my")
    public Result<List<Organization>> getMyOrganizations(@AuthenticationPrincipal Long userId) {
        return Result.ok(organizationService.getUserOrganizations(userId));
    }

    @PostMapping
    public Result<Organization> createOrganization(
            @AuthenticationPrincipal Long userId,
            @RequestBody Map<String, String> payload) {
        String name = payload.get("name");
        String desc = payload.get("description");
        String logo = payload.get("logoUrl");
        if (name == null || name.isBlank()) {
            return Result.fail(400, "组织名称不能为空");
        }
        return Result.ok(organizationService.createOrganization(userId, name, desc, logo));
    }

    /**
     * 申请加入组织（4.2 审批制）：创建待审批申请，组织管理员通过后才能加入
     */
    @PostMapping("/join")
    public Result<Void> joinOrganization(
            @AuthenticationPrincipal Long userId,
            @RequestBody Map<String, String> payload) {
        String inviteCode = payload.get("inviteCode");
        if (inviteCode == null || inviteCode.isBlank()) {
            return Result.fail(400, "邀请码不能为空");
        }
        try {
            organizationService.requestJoinOrganization(userId, inviteCode);
            return Result.ok();
        } catch (Exception e) {
            return Result.fail(400, e.getMessage());
        }
    }

    /**
     * 我的加入申请记录（申请人查看审批进度）
     */
    @GetMapping("/my-join-requests")
    public Result<List<Map<String, Object>>> myJoinRequests(@AuthenticationPrincipal Long userId) {
        return Result.ok(organizationService.getMyJoinRequests(userId));
    }

    /**
     * 组织的加入申请列表（仅组织管理员）
     */
    @GetMapping("/{orgId}/join-requests")
    public Result<List<Map<String, Object>>> joinRequests(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId,
            @RequestParam(required = false) String status) {
        try {
            return Result.ok(organizationService.getJoinRequests(userId, orgId, status));
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 通过加入申请（仅组织管理员）
     */
    @PostMapping("/{orgId}/join-requests/{requestId}/approve")
    public Result<Void> approveJoinRequest(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId,
            @PathVariable Long requestId,
            @RequestBody(required = false) Map<String, String> body) {
        try {
            organizationService.approveJoinRequest(userId, orgId, requestId,
                    body != null ? body.get("reason") : null);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 驳回加入申请（仅组织管理员，可填原因）
     */
    @PostMapping("/{orgId}/join-requests/{requestId}/reject")
    public Result<Void> rejectJoinRequest(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId,
            @PathVariable Long requestId,
            @RequestBody(required = false) Map<String, String> body) {
        try {
            organizationService.rejectJoinRequest(userId, orgId, requestId,
                    body != null ? body.get("reason") : null);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    @GetMapping("/{orgId}/members")
    public Result<List<Map<String, Object>>> getMembers(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId) {
        if (!organizationService.isMember(userId, orgId)) {
            return Result.fail(403, "无权查看该组织成员");
        }
        return Result.ok(organizationService.getOrganizationMembers(orgId));
    }

    /**
     * 设置成员角色（仅所有者）
     * @param role admin / member
     */
    @PutMapping("/{orgId}/members/{memberId}/role")
    public Result<Void> setMemberRole(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId,
            @PathVariable Long memberId,
            @RequestBody Map<String, String> body) {
        try {
            organizationService.updateMemberRole(userId, orgId, memberId, body.get("role"));
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 移除成员（所有者或管理员；管理员只能移除普通成员）
     */
    @DeleteMapping("/{orgId}/members/{memberId}")
    public Result<Void> removeMember(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId,
            @PathVariable Long memberId) {
        try {
            organizationService.removeMember(userId, orgId, memberId);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 退出组织（所有者需先转让所有权）
     */
    @PostMapping("/{orgId}/leave")
    public Result<Void> leave(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId) {
        try {
            organizationService.leaveOrganization(userId, orgId);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 转让所有权（仅所有者）
     */
    @PostMapping("/{orgId}/transfer")
    public Result<Void> transferOwnership(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId,
            @RequestBody Map<String, Long> body) {
        Long newOwnerId = body.get("newOwnerId");
        if (newOwnerId == null) {
            return Result.fail(400, "newOwnerId 不能为空");
        }
        try {
            organizationService.transferOwnership(userId, orgId, newOwnerId);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 创建子组织（部门，仅组织管理员）
     */
    @PostMapping("/{orgId}/sub")
    public Result<Organization> createSubOrganization(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId,
            @RequestBody Map<String, String> body) {
        String name = body.get("name");
        if (name == null || name.isBlank()) {
            return Result.fail(400, "部门名称不能为空");
        }
        try {
            return Result.ok(organizationService.createSubOrganization(userId, orgId, name, body.get("description"), body.get("type")));
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 组织架构树（含下级部门）
     */
    @GetMapping("/{orgId}/tree")
    public Result<List<Organization>> getTree(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId) {
        if (!organizationService.isMember(userId, orgId)) {
            return Result.fail(403, "无权查看该组织架构");
        }
        return Result.ok(organizationService.getOrganizationTree(orgId));
    }

    @PostMapping("/{orgId}/invite-code/refresh")
    public Result<Map<String, String>> refreshInviteCode(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long orgId) {
        try {
            String newCode = organizationService.refreshInviteCode(userId, orgId);
            return Result.ok(Map.of("inviteCode", newCode));
        } catch (Exception e) {
            return Result.fail(400, e.getMessage());
        }
    }
}
