package com.biaofan.service;

import com.biaofan.entity.Organization;
import com.biaofan.entity.OrganizationMember;

import java.util.List;
import java.util.Map;

public interface OrganizationService {
    /**
     * 创建组织
     */
    Organization createOrganization(Long userId, String name, String description, String logoUrl);

    /**
     * 创建子组织（部门）
     */
    Organization createSubOrganization(Long userId, Long parentId, String name, String description, String type);

    /**
     * 获取组织树
     */
    List<Organization> getOrganizationTree(Long rootOrgId);

    /**
     * 申请加入组织（4.2 审批制）：创建待审批申请并通知组织管理员
     */
    void requestJoinOrganization(Long userId, String inviteCode);

    /**
     * 获取组织待审批的加入申请（仅组织管理员）
     */
    List<Map<String, Object>> getJoinRequests(Long operatorId, Long orgId, String status);

    /**
     * 审批加入申请（仅组织管理员）：通过后申请人成为组织成员并收到通知
     */
    void approveJoinRequest(Long operatorId, Long orgId, Long requestId, String reason);

    /**
     * 驳回加入申请（仅组织管理员）
     */
    void rejectJoinRequest(Long operatorId, Long orgId, Long requestId, String reason);

    /**
     * 我的加入申请记录（申请人查看审批进度）
     */
    List<Map<String, Object>> getMyJoinRequests(Long userId);

    /**
     * 加入组织
     */
    void joinOrganization(Long userId, String inviteCode);

    /**
     * 获取用户加入的组织列表
     */
    List<Organization> getUserOrganizations(Long userId);

    /**
     * 获取组织成员列表
     */
    List<Map<String, Object>> getOrganizationMembers(Long orgId);

    /**
     * 刷新邀请码
     */
    String refreshInviteCode(Long userId, Long orgId);
    
    /**
     * 验证用户是否在组织中
     */
    boolean isMember(Long userId, Long orgId);

    /**
     * 验证用户是否为组织所有者或管理员
     */
    boolean isAdmin(Long userId, Long orgId);

    /**
     * 获取用户担任所有者或管理员的组织 ID 列表
     */
    List<Long> listAdminOrgIds(Long userId);

    /**
     * 设置成员角色（仅所有者）：role 只能是 admin 或 member
     */
    void updateMemberRole(Long operatorId, Long orgId, Long memberId, String role);

    /**
     * 移除成员（所有者或管理员；管理员只能移除普通成员）
     */
    void removeMember(Long operatorId, Long orgId, Long memberId);

    /**
     * 退出组织（所有者需先转让所有权）
     */
    void leaveOrganization(Long userId, Long orgId);

    /**
     * 转让所有权（仅所有者）：新所有者须为组织成员
     */
    void transferOwnership(Long ownerId, Long orgId, Long newOwnerId);

    /**
     * 获取组织所有者ID
     */
    Long getOwnerId(Long orgId);

    /**
     * 获取组织管理员(owner + admin)列表
     */
    List<Long> listAdmins(Long orgId);

    /**
     * 查询用户在组织中的角色；不是成员时返回 null
     */
    String getMemberRole(Long orgId, Long userId);
}
