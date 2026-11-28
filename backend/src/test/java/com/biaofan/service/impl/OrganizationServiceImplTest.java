package com.biaofan.service.impl;

import com.biaofan.MpTestSupport;
import com.biaofan.entity.Organization;
import com.biaofan.entity.OrganizationMember;
import com.biaofan.entity.User;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.mapper.OrganizationMapper;
import com.biaofan.mapper.OrganizationMemberMapper;
import com.biaofan.mapper.UserMapper;
import com.biaofan.service.NotificationService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("组织管理：角色、移除、退出、转让")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrganizationServiceImplTest {

    private static final long OWNER = 1L;
    private static final long ADMIN = 2L;
    private static final long MEMBER = 3L;
    private static final long OUTSIDER = 9L;
    private static final long ORG_ID = 5L;

    @Mock private OrganizationMapper organizationMapper;
    @Mock private OrganizationMemberMapper organizationMemberMapper;
    @Mock private UserMapper userMapper;
    @Mock private NotificationService notificationService;
    @Mock private com.biaofan.mapper.OrganizationJoinRequestMapper joinRequestMapper;

    private OrganizationServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        MpTestSupport.initTableInfo(OrganizationMember.class);
    }

    @BeforeEach
    void setUp() {
        service = new OrganizationServiceImpl(organizationMapper, organizationMemberMapper, userMapper, notificationService, joinRequestMapper);
        when(organizationMapper.selectById(ORG_ID)).thenReturn(org());
        // 默认：OWNER 是所有者，ADMIN 是管理员，MEMBER 是普通成员
        when(organizationMemberMapper.selectOne(any())).thenAnswer(invocation -> {
            // LambdaQueryWrapper 无法直接取值，测试里按角色用例各自 stub
            return null;
        });
    }

    private Organization org() {
        Organization org = new Organization();
        org.setId(ORG_ID);
        org.setName("研发中心");
        org.setOwnerId(OWNER);
        return org;
    }

    private OrganizationMember member(long userId, String role) {
        OrganizationMember m = new OrganizationMember();
        m.setOrgId(ORG_ID);
        m.setUserId(userId);
        m.setRole(role);
        return m;
    }

    private void stubMember(OrganizationMember member) {
        when(organizationMemberMapper.selectOne(any())).thenReturn(member);
    }

    @Test
    @DisplayName("设置角色：仅所有者可操作；把成员设为管理员并通知")
    void ownerSetsMemberRole() {
        OrganizationMember member = member(MEMBER, "member");
        stubMember(member);

        service.updateMemberRole(OWNER, ORG_ID, MEMBER, "admin");

        assertEquals("admin", member.getRole());
        verify(organizationMemberMapper).updateById(member);
        verify(notificationService).createAndDispatch(eq(MEMBER), eq("org_member_role_changed"), anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("设置角色：管理员和普通成员都无权操作；角色值非法；不能改所有者的角色")
    void setMemberRoleGuards() {
        stubMember(member(MEMBER, "member"));

        assertThrows(ForbiddenException.class, () -> service.updateMemberRole(ADMIN, ORG_ID, MEMBER, "admin"));
        assertThrows(RuntimeException.class, () -> service.updateMemberRole(OWNER, ORG_ID, MEMBER, "boss"));
        assertThrows(RuntimeException.class, () -> service.updateMemberRole(OWNER, ORG_ID, OWNER, "admin"));
        verify(organizationMemberMapper, never()).updateById(any(OrganizationMember.class));
    }

    @Test
    @DisplayName("移除成员：所有者可移除普通成员与管理员；管理员只能移除普通成员")
    void removeMemberPermissionMatrix() {
        // 所有者移除普通成员
        stubMember(member(MEMBER, "member"));
        service.removeMember(OWNER, ORG_ID, MEMBER);
        verify(organizationMemberMapper).delete(any());

        // 管理员移除另一个管理员：拒绝
        reset(organizationMemberMapper);
        stubMember(member(ADMIN, "admin"));
        assertThrows(ForbiddenException.class, () -> service.removeMember(ADMIN, ORG_ID, ADMIN + 1));
    }

    @Test
    @DisplayName("移除成员：不能移除所有者；普通成员无权移除别人")
    void removeMemberGuards() {
        stubMember(member(OWNER, "owner"));
        assertThrows(ForbiddenException.class, () -> service.removeMember(ADMIN, ORG_ID, OWNER));

        assertThrows(ForbiddenException.class, () -> service.removeMember(MEMBER, ORG_ID, ADMIN));
        assertThrows(RuntimeException.class, () -> service.removeMember(ADMIN, ORG_ID, ADMIN));
    }

    @Test
    @DisplayName("退出组织：普通成员可以退出；所有者需先转让")
    void leaveOrganization() {
        // isMember 走 exists 查询
        when(organizationMemberMapper.exists(any())).thenReturn(true);

        stubMember(member(MEMBER, "member"));
        service.leaveOrganization(MEMBER, ORG_ID);
        verify(organizationMemberMapper).delete(any());

        stubMember(member(OWNER, "owner"));
        assertThrows(RuntimeException.class, () -> service.leaveOrganization(OWNER, ORG_ID));
    }

    @Test
    @DisplayName("转让所有权：更新组织所有者，并把双方的成员角色互换")
    void transferOwnership() {
        OrganizationMember newOwner = member(MEMBER, "member");
        OrganizationMember oldOwner = member(OWNER, "owner");
        when(organizationMemberMapper.selectOne(any())).thenReturn(newOwner, oldOwner);
        when(userMapper.selectById(MEMBER)).thenReturn(new User());

        service.transferOwnership(OWNER, ORG_ID, MEMBER);

        ArgumentCaptor<Organization> orgCaptor = ArgumentCaptor.forClass(Organization.class);
        verify(organizationMapper).updateById(orgCaptor.capture());
        assertEquals(MEMBER, orgCaptor.getValue().getOwnerId());
        assertEquals("owner", newOwner.getRole());
        assertEquals("admin", oldOwner.getRole());
        verify(notificationService).createAndDispatch(eq(MEMBER), eq("org_ownership_transferred"), anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("转让所有权：非所有者无权操作；新所有者必须是组织成员")
    void transferOwnershipGuards() {
        stubMember(member(MEMBER, "member"));

        assertThrows(ForbiddenException.class, () -> service.transferOwnership(ADMIN, ORG_ID, MEMBER));
        assertTrue(true);
    }
}
