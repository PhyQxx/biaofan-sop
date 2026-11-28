package com.biaofan.service;

import com.biaofan.entity.Organization;
import com.biaofan.entity.Sop;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.exception.NotFoundException;
import com.biaofan.mapper.SopMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * SOP 访问权限判断
 * - 个人 SOP：仅创建者可查看、可编辑
 * - 组织 SOP：成员可查看；创建者或组织所有者/管理员可编辑
 * - share_scope = sub_shared 的组织 SOP：下级组织的成员也可查看
 */
@Service
@RequiredArgsConstructor
public class SopAccessService {

    /** 共享范围：向下级组织开放 */
    private static final String SHARE_SCOPE_SUB_SHARED = "sub_shared";

    private final SopMapper sopMapper;
    private final OrganizationService organizationService;

    /**
     * 用户与组织的关系：直接加入的组织，以及这些组织的所有上级组织
     */
    public static class OrgScope {
        /** 直接加入的组织 ID */
        private final List<Long> memberOrgIds = new ArrayList<>();
        /** 本组织 + 祖先组织 ID */
        private final Set<Long> visibleOrgIds = new LinkedHashSet<>();

        public List<Long> getMemberOrgIds() {
            return memberOrgIds;
        }

        public Set<Long> getVisibleOrgIds() {
            return visibleOrgIds;
        }
    }

    /**
     * 是否可查看该 SOP
     */
    public boolean canView(Sop sop, Long userId) {
        if (sop == null || userId == null) {
            return false;
        }
        if (sop.getOrgId() == null) {
            return userId.equals(sop.getUserId());
        }
        if (userId.equals(sop.getUserId()) || organizationService.isMember(userId, sop.getOrgId())) {
            return true;
        }
        // 上级组织共享的 SOP：用户所在组织的路径包含该组织 ID 即可查看
        return SHARE_SCOPE_SUB_SHARED.equals(sop.getShareScope())
                && getOrgScope(userId).getVisibleOrgIds().contains(sop.getOrgId());
    }

    /**
     * 是否可编辑该 SOP（创建者，或组织 SOP 所在组织的所有者/管理员）
     */
    public boolean canEdit(Sop sop, Long userId) {
        if (sop == null || userId == null) {
            return false;
        }
        if (userId.equals(sop.getUserId())) {
            return true;
        }
        return sop.getOrgId() != null && organizationService.isAdmin(userId, sop.getOrgId());
    }

    /**
     * 加载 SOP 并校验可查看
     */
    public Sop getVisibleSop(Long sopId, Long userId) {
        Sop sop = sopMapper.selectById(sopId);
        if (sop == null) {
            throw new NotFoundException("SOP不存在");
        }
        if (!canView(sop, userId)) {
            throw new ForbiddenException("无权访问该SOP");
        }
        return sop;
    }

    /**
     * 校验可编辑，不可编辑时抛出 403
     */
    public void assertCanEdit(Sop sop, Long userId) {
        if (!canEdit(sop, userId)) {
            throw new ForbiddenException("无权编辑该SOP");
        }
    }

    /**
     * 查询用户与组织的关系
     */
    public OrgScope getOrgScope(Long userId) {
        OrgScope scope = new OrgScope();
        List<Organization> orgs = organizationService.getUserOrganizations(userId);
        for (Organization org : orgs) {
            scope.memberOrgIds.add(org.getId());
            scope.visibleOrgIds.add(org.getId());
            if (org.getPath() != null) {
                // 路径格式：,1,5,10,（自身及全部祖先）
                Arrays.stream(org.getPath().split(","))
                        .filter(s -> !s.isBlank())
                        .forEach(s -> {
                            try {
                                scope.visibleOrgIds.add(Long.valueOf(s));
                            } catch (NumberFormatException ignored) {
                                // 路径数据异常时忽略该段
                            }
                        });
            }
        }
        return scope;
    }
}
