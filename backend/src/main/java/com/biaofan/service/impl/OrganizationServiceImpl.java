package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.entity.Organization;
import com.biaofan.entity.OrganizationMember;
import com.biaofan.entity.User;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.exception.NotFoundException;
import com.biaofan.mapper.OrganizationMapper;
import com.biaofan.mapper.OrganizationMemberMapper;
import com.biaofan.mapper.UserMapper;
import com.biaofan.service.NotificationService;
import com.biaofan.service.OrganizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrganizationServiceImpl implements OrganizationService {

    private final OrganizationMapper organizationMapper;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final UserMapper userMapper;
    private final NotificationService notificationService;
    private final com.biaofan.mapper.OrganizationJoinRequestMapper joinRequestMapper;

    /** 可分配的成员角色 */
    private static final java.util.Set<String> ASSIGNABLE_ROLES = java.util.Set.of("admin", "member");

    private Organization requireOrg(Long orgId) {
        Organization org = organizationMapper.selectById(orgId);
        if (org == null) throw new NotFoundException("组织不存在");
        return org;
    }

    private OrganizationMember requireMember(Long orgId, Long userId) {
        OrganizationMember member = organizationMemberMapper.selectOne(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getOrgId, orgId)
                        .eq(OrganizationMember::getUserId, userId)
                        .last("LIMIT 1"));
        if (member == null) throw new NotFoundException("该用户不是组织成员");
        return member;
    }

    @Override
    @Transactional
    public void updateMemberRole(Long operatorId, Long orgId, Long memberId, String role) {
        if (role == null || !ASSIGNABLE_ROLES.contains(role)) {
            throw new RuntimeException("角色只能是 admin 或 member");
        }
        Organization org = requireOrg(orgId);
        if (!org.getOwnerId().equals(operatorId)) {
            throw new ForbiddenException("仅组织所有者可以设置成员角色");
        }
        if (memberId.equals(org.getOwnerId())) {
            throw new RuntimeException("不能修改所有者的角色");
        }
        OrganizationMember member = requireMember(orgId, memberId);
        if (role.equals(member.getRole())) return;

        member.setRole(role);
        organizationMemberMapper.updateById(member);
        notificationService.createAndDispatch(memberId, "org_member_role_changed", "组织角色变更",
                "您在组织「" + org.getName() + "」中的角色已变更为" + ("admin".equals(role) ? "管理员" : "成员") + "。",
                "organization", orgId);
    }

    @Override
    @Transactional
    public void removeMember(Long operatorId, Long orgId, Long memberId) {
        Organization org = requireOrg(orgId);
        boolean operatorIsOwner = org.getOwnerId().equals(operatorId);
        if (!operatorIsOwner && !isAdmin(operatorId, orgId)) {
            throw new ForbiddenException("无权移除成员");
        }
        if (memberId.equals(org.getOwnerId())) {
            throw new ForbiddenException("不能移除组织所有者");
        }
        if (memberId.equals(operatorId)) {
            throw new RuntimeException("不能移除自己，请使用退出组织");
        }
        OrganizationMember member = requireMember(orgId, memberId);
        // 管理员只能移除普通成员，不能动其他管理员
        if (!operatorIsOwner && !"member".equals(member.getRole())) {
            throw new ForbiddenException("管理员只能移除普通成员");
        }

        organizationMemberMapper.delete(new LambdaQueryWrapper<OrganizationMember>()
                .eq(OrganizationMember::getOrgId, orgId)
                .eq(OrganizationMember::getUserId, memberId));
        notificationService.createAndDispatch(memberId, "org_member_removed", "已被移出组织",
                "您已被移出组织「" + org.getName() + "」。", "organization", orgId);
    }

    @Override
    @Transactional
    public void leaveOrganization(Long userId, Long orgId) {
        Organization org = requireOrg(orgId);
        if (!isMember(userId, orgId)) {
            throw new NotFoundException("您不是该组织的成员");
        }
        if (org.getOwnerId().equals(userId)) {
            throw new RuntimeException("所有者不能直接退出，请先转让所有权");
        }
        organizationMemberMapper.delete(new LambdaQueryWrapper<OrganizationMember>()
                .eq(OrganizationMember::getOrgId, orgId)
                .eq(OrganizationMember::getUserId, userId));
    }

    @Override
    @Transactional
    public void transferOwnership(Long ownerId, Long orgId, Long newOwnerId) {
        Organization org = requireOrg(orgId);
        if (!org.getOwnerId().equals(ownerId)) {
            throw new ForbiddenException("仅组织所有者可以转让所有权");
        }
        if (newOwnerId.equals(ownerId)) return;
        OrganizationMember newOwnerMember = requireMember(orgId, newOwnerId);
        OrganizationMember oldOwnerMember = requireMember(orgId, ownerId);
        User newOwner = userMapper.selectById(newOwnerId);

        org.setOwnerId(newOwnerId);
        organizationMapper.updateById(org);
        newOwnerMember.setRole("owner");
        organizationMemberMapper.updateById(newOwnerMember);
        oldOwnerMember.setRole("admin");
        organizationMemberMapper.updateById(oldOwnerMember);

        notificationService.createAndDispatch(newOwnerId, "org_ownership_transferred", "组织所有权转让",
                "用户已把组织「" + org.getName() + "」的所有权转让给您，您现在是该组织的所有者。",
                "organization", orgId);
    }

    @Override
    @Transactional
    public Organization createOrganization(Long userId, String name, String description, String logoUrl) {
        Organization org = new Organization();
        org.setName(name);
        org.setOwnerId(userId);
        org.setDescription(description);
        org.setLogoUrl(logoUrl);
        org.setType("company");
        org.setInviteCode(generateInviteCode());
        org.setCreatedAt(LocalDateTime.now());
        org.setUpdatedAt(LocalDateTime.now());
        organizationMapper.insert(org);
        
        // 设置初始路径
        org.setPath("," + org.getId() + ",");
        organizationMapper.updateById(org);

        OrganizationMember member = new OrganizationMember();
        member.setOrgId(org.getId());
        member.setUserId(userId);
        member.setRole("owner");
        member.setJoinedAt(LocalDateTime.now());
        organizationMemberMapper.insert(member);

        return org;
    }

    @Override
    @Transactional
    public Organization createSubOrganization(Long userId, Long parentId, String name, String description, String type) {
        Organization parent = organizationMapper.selectById(parentId);
        if (parent == null) throw new RuntimeException("父级组织不存在");
        
        // 验证权限 (必须是父级组织的管理员)
        if (!listAdmins(parentId).contains(userId)) {
            throw new RuntimeException("无权在父级组织下创建子组织");
        }

        Organization sub = new Organization();
        sub.setParentId(parentId);
        sub.setName(name);
        sub.setOwnerId(parent.getOwnerId()); // 默认继承所有者
        sub.setDescription(description);
        sub.setType(type != null ? type : "department");
        sub.setCreatedAt(LocalDateTime.now());
        sub.setUpdatedAt(LocalDateTime.now());
        organizationMapper.insert(sub);
        
        // 设置路径: 父级路径 + 子级ID
        sub.setPath(parent.getPath() + sub.getId() + ",");
        organizationMapper.updateById(sub);
        
        return sub;
    }

    @Override
    public List<Organization> getOrganizationTree(Long rootOrgId) {
        Organization root = organizationMapper.selectById(rootOrgId);
        if (root == null) return List.of();
        
        // 使用 path 以前缀匹配方式查询所有子孙节点
        return organizationMapper.selectList(new LambdaQueryWrapper<Organization>()
                .likeRight(Organization::getPath, root.getPath()));
    }

    @Override
    @Transactional
    public void requestJoinOrganization(Long userId, String inviteCode) {
        Organization org = organizationMapper.selectOne(
                new LambdaQueryWrapper<Organization>().eq(Organization::getInviteCode, inviteCode));
        if (org == null) {
            throw new NotFoundException("邀请码无效或组织不存在");
        }
        if ("disabled".equals(org.getStatus())) {
            throw new ForbiddenException("该组织已停用，暂不接受加入");
        }
        if (isMember(userId, org.getId())) {
            throw new RuntimeException("您已经加入该组织");
        }

        // 同一组织同一用户只允许一条申请记录
        com.biaofan.entity.OrganizationJoinRequest existing = joinRequestMapper.selectOne(
                new LambdaQueryWrapper<com.biaofan.entity.OrganizationJoinRequest>()
                        .eq(com.biaofan.entity.OrganizationJoinRequest::getOrgId, org.getId())
                        .eq(com.biaofan.entity.OrganizationJoinRequest::getUserId, userId)
                        .last("LIMIT 1"));
        if (existing != null) {
            if ("pending".equals(existing.getStatus())) {
                throw new RuntimeException("您已提交过申请，等待管理员审批");
            }
            // 已驳回的申请允许重新提交
            existing.setStatus("pending");
            existing.setReason(null);
            existing.setReviewedBy(null);
            existing.setReviewedAt(null);
            existing.setCreatedAt(java.time.LocalDateTime.now());
            joinRequestMapper.updateById(existing);
        } else {
            com.biaofan.entity.OrganizationJoinRequest request = new com.biaofan.entity.OrganizationJoinRequest();
            request.setOrgId(org.getId());
            request.setUserId(userId);
            request.setStatus("pending");
            request.setCreatedAt(java.time.LocalDateTime.now());
            joinRequestMapper.insert(request);
        }

        // 通知组织管理员
        for (Long adminId : listAdmins(org.getId())) {
            notificationService.createAndDispatch(adminId, "org_join_requested", "加入组织申请",
                    "有用户申请加入组织「" + org.getName() + "」，请及时审批。", "organization", org.getId());
        }
    }

    @Override
    public List<Map<String, Object>> getJoinRequests(Long operatorId, Long orgId, String status) {
        if (!isAdmin(operatorId, orgId)) {
            throw new ForbiddenException("仅组织管理员可以查看加入申请");
        }
        LambdaQueryWrapper<com.biaofan.entity.OrganizationJoinRequest> q =
                new LambdaQueryWrapper<com.biaofan.entity.OrganizationJoinRequest>()
                        .eq(com.biaofan.entity.OrganizationJoinRequest::getOrgId, orgId)
                        .orderByDesc(com.biaofan.entity.OrganizationJoinRequest::getId);
        if (status != null && !status.isBlank()) {
            q.eq(com.biaofan.entity.OrganizationJoinRequest::getStatus, status);
        }
        List<com.biaofan.entity.OrganizationJoinRequest> list = joinRequestMapper.selectList(q);
        if (list.isEmpty()) return List.of();

        java.util.Set<Long> userIds = list.stream()
                .map(com.biaofan.entity.OrganizationJoinRequest::getUserId).collect(Collectors.toSet());
        Map<Long, User> userMap = userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));
        Organization org = organizationMapper.selectById(orgId);

        return list.stream().map(r -> {
            User applicant = userMap.get(r.getUserId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", r.getId());
            item.put("userId", r.getUserId());
            item.put("username", applicant != null ? applicant.getUsername() : "用户" + r.getUserId());
            item.put("orgName", org != null ? org.getName() : null);
            item.put("status", r.getStatus());
            item.put("reason", r.getReason());
            item.put("reviewedAt", r.getReviewedAt());
            item.put("createdAt", r.getCreatedAt());
            return item;
        }).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void approveJoinRequest(Long operatorId, Long orgId, Long requestId, String reason) {
        if (!isAdmin(operatorId, orgId)) {
            throw new ForbiddenException("仅组织管理员可以审批加入申请");
        }
        com.biaofan.entity.OrganizationJoinRequest request = joinRequestMapper.selectById(requestId);
        if (request == null || !request.getOrgId().equals(orgId)) {
            throw new NotFoundException("申请记录不存在");
        }
        if (!"pending".equals(request.getStatus())) {
            throw new RuntimeException("该申请已处理");
        }
        if (isMember(request.getUserId(), orgId)) {
            // 已是成员（可能通过其他途径加入）：直接关闭申请
            request.setStatus("approved");
            request.setReviewedBy(operatorId);
            request.setReviewedAt(java.time.LocalDateTime.now());
            joinRequestMapper.updateById(request);
            return;
        }

        OrganizationMember member = new OrganizationMember();
        member.setOrgId(orgId);
        member.setUserId(request.getUserId());
        member.setRole("member");
        member.setJoinedAt(java.time.LocalDateTime.now());
        organizationMemberMapper.insert(member);

        request.setStatus("approved");
        request.setReviewedBy(operatorId);
        request.setReviewedAt(java.time.LocalDateTime.now());
        joinRequestMapper.updateById(request);

        Organization org = organizationMapper.selectById(orgId);
        notificationService.createAndDispatch(request.getUserId(), "org_join_approved", "加入组织申请已通过",
                "您加入组织「" + (org != null ? org.getName() : "") + "」的申请已通过。", "organization", orgId);
    }

    @Override
    @Transactional
    public void rejectJoinRequest(Long operatorId, Long orgId, Long requestId, String reason) {
        if (!isAdmin(operatorId, orgId)) {
            throw new ForbiddenException("仅组织管理员可以审批加入申请");
        }
        com.biaofan.entity.OrganizationJoinRequest request = joinRequestMapper.selectById(requestId);
        if (request == null || !request.getOrgId().equals(orgId)) {
            throw new NotFoundException("申请记录不存在");
        }
        if (!"pending".equals(request.getStatus())) {
            throw new RuntimeException("该申请已处理");
        }
        request.setStatus("rejected");
        request.setReason(reason);
        request.setReviewedBy(operatorId);
        request.setReviewedAt(java.time.LocalDateTime.now());
        joinRequestMapper.updateById(request);

        Organization org = organizationMapper.selectById(orgId);
        notificationService.createAndDispatch(request.getUserId(), "org_join_rejected", "加入组织申请被驳回",
                "您加入组织「" + (org != null ? org.getName() : "") + "」的申请被驳回"
                        + (reason != null && !reason.isBlank() ? "：" + reason : "。"),
                "organization", orgId);
    }

    @Override
    public List<Map<String, Object>> getMyJoinRequests(Long userId) {
        List<com.biaofan.entity.OrganizationJoinRequest> list = joinRequestMapper.selectList(
                new LambdaQueryWrapper<com.biaofan.entity.OrganizationJoinRequest>()
                        .eq(com.biaofan.entity.OrganizationJoinRequest::getUserId, userId)
                        .orderByDesc(com.biaofan.entity.OrganizationJoinRequest::getId));
        if (list.isEmpty()) return List.of();

        List<Long> orgIds = list.stream()
                .map(com.biaofan.entity.OrganizationJoinRequest::getOrgId).collect(Collectors.toList());
        Map<Long, Organization> orgMap = organizationMapper.selectBatchIds(orgIds).stream()
                .collect(Collectors.toMap(Organization::getId, o -> o));
        return list.stream().map(r -> {
            Organization org = orgMap.get(r.getOrgId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", r.getId());
            item.put("orgId", r.getOrgId());
            item.put("orgName", org != null ? org.getName() : "组织已解散");
            item.put("status", r.getStatus());
            item.put("reason", r.getReason());
            item.put("createdAt", r.getCreatedAt());
            return item;
        }).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void joinOrganization(Long userId, String inviteCode) {
        Organization org = organizationMapper.selectOne(
                new LambdaQueryWrapper<Organization>().eq(Organization::getInviteCode, inviteCode)
        );
        if (org == null) {
            throw new RuntimeException("邀请码无效或组织不存在");
        }

        boolean exists = organizationMemberMapper.exists(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getOrgId, org.getId())
                        .eq(OrganizationMember::getUserId, userId)
        );
        if (exists) {
            throw new RuntimeException("您已经加入该组织");
        }

        OrganizationMember member = new OrganizationMember();
        member.setOrgId(org.getId());
        member.setUserId(userId);
        member.setRole("member");
        member.setJoinedAt(LocalDateTime.now());
        organizationMemberMapper.insert(member);
    }

    @Override
    public List<Organization> getUserOrganizations(Long userId) {
        List<OrganizationMember> members = organizationMemberMapper.selectList(
                new LambdaQueryWrapper<OrganizationMember>().eq(OrganizationMember::getUserId, userId)
        );
        if (members.isEmpty()) return List.of();

        List<Long> orgIds = members.stream().map(OrganizationMember::getOrgId).collect(Collectors.toList());
        return organizationMapper.selectBatchIds(orgIds);
    }

    @Override
    public List<Map<String, Object>> getOrganizationMembers(Long orgId) {
        List<OrganizationMember> members = organizationMemberMapper.selectList(
                new LambdaQueryWrapper<OrganizationMember>().eq(OrganizationMember::getOrgId, orgId)
        );
        if (members.isEmpty()) return List.of();

        List<Long> userIds = members.stream().map(OrganizationMember::getUserId).collect(Collectors.toList());
        List<User> users = userMapper.selectBatchIds(userIds);
        Map<Long, User> userMap = users.stream().collect(Collectors.toMap(User::getId, u -> u));

        return members.stream().map(m -> {
            User u = userMap.get(m.getUserId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("userId", m.getUserId());
            item.put("username", u != null ? u.getUsername() : "未知");
            item.put("role", m.getRole());
            item.put("joinedAt", m.getJoinedAt());
            return item;
        }).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public String refreshInviteCode(Long userId, Long orgId) {
        Organization org = organizationMapper.selectById(orgId);
        if (org == null) throw new RuntimeException("组织不存在");
        if (!org.getOwnerId().equals(userId)) {
            throw new RuntimeException("仅所有者可刷新邀请码");
        }

        String newCode = generateInviteCode();
        org.setInviteCode(newCode);
        organizationMapper.updateById(org);
        return newCode;
    }

    @Override
    public boolean isMember(Long userId, Long orgId) {
        if (userId == null || orgId == null) return false;
        return organizationMemberMapper.exists(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getOrgId, orgId)
                        .eq(OrganizationMember::getUserId, userId)
        );
    }

    @Override
    public boolean isAdmin(Long userId, Long orgId) {
        if (userId == null || orgId == null) return false;
        return organizationMemberMapper.exists(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getOrgId, orgId)
                        .eq(OrganizationMember::getUserId, userId)
                        .in(OrganizationMember::getRole, "owner", "admin")
        );
    }

    @Override
    public List<Long> listAdminOrgIds(Long userId) {
        if (userId == null) return List.of();
        return organizationMemberMapper.selectList(
                        new LambdaQueryWrapper<OrganizationMember>()
                                .eq(OrganizationMember::getUserId, userId)
                                .in(OrganizationMember::getRole, "owner", "admin")
                )
                .stream().map(OrganizationMember::getOrgId).distinct().collect(Collectors.toList());
    }

    @Override
    public String getMemberRole(Long orgId, Long userId) {
        if (orgId == null || userId == null) return null;
        OrganizationMember member = organizationMemberMapper.selectOne(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getOrgId, orgId)
                        .eq(OrganizationMember::getUserId, userId)
                        .last("LIMIT 1"));
        return member != null ? member.getRole() : null;
    }

    @Override
    public Long getOwnerId(Long orgId) {
        Organization org = organizationMapper.selectById(orgId);
        return org != null ? org.getOwnerId() : null;
    }

    @Override
    public List<Long> listAdmins(Long orgId) {
        if (orgId == null) return List.of();
        return organizationMemberMapper.selectList(new LambdaQueryWrapper<OrganizationMember>()
                .eq(OrganizationMember::getOrgId, orgId)
                .in(OrganizationMember::getRole, "owner", "admin"))
                .stream().map(OrganizationMember::getUserId).collect(Collectors.toList());
    }

    private String generateInviteCode() {
        return UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }
}
