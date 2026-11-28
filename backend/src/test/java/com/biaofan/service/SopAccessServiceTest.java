package com.biaofan.service;

import com.biaofan.entity.Organization;
import com.biaofan.entity.Sop;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.exception.NotFoundException;
import com.biaofan.mapper.SopMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("SOP 访问权限判断")
@ExtendWith(MockitoExtension.class)
class SopAccessServiceTest {

    private static final long OWNER = 7L;
    private static final long OTHER = 8L;
    private static final long ORG_ID = 5L;

    @Mock
    private SopMapper sopMapper;
    @Mock
    private OrganizationService organizationService;

    @InjectMocks
    private SopAccessService service;

    private Sop personalSop() {
        Sop sop = new Sop();
        sop.setId(1L);
        sop.setUserId(OWNER);
        sop.setOrgId(null);
        return sop;
    }

    private Sop orgSop(String shareScope) {
        Sop sop = new Sop();
        sop.setId(2L);
        sop.setUserId(OWNER);
        sop.setOrgId(ORG_ID);
        sop.setShareScope(shareScope);
        return sop;
    }

    private Organization org(long id, String path) {
        Organization org = new Organization();
        org.setId(id);
        org.setPath(path);
        return org;
    }

    @Test
    @DisplayName("个人 SOP：仅创建者可查看，其他人不可查看也不可编辑")
    void personalSopOnlyVisibleToOwner() {
        assertTrue(service.canView(personalSop(), OWNER));
        assertTrue(service.canEdit(personalSop(), OWNER));

        assertFalse(service.canView(personalSop(), OTHER));
        assertFalse(service.canEdit(personalSop(), OTHER));
        // 他人与个人 SOP 无组织关系，不应触发组织查询
        verify(organizationService, never()).isAdmin(anyLong(), anyLong());
    }

    @Test
    @DisplayName("组织 SOP：成员可查看，非成员不可查看")
    void orgSopVisibleToMembers() {
        Sop sop = orgSop("private");
        when(organizationService.isMember(OTHER, ORG_ID)).thenReturn(true);

        assertTrue(service.canView(sop, OTHER));

        when(organizationService.isMember(9L, ORG_ID)).thenReturn(false);
        assertFalse(service.canView(sop, 9L));
    }

    @Test
    @DisplayName("上级组织共享（sub_shared）的 SOP：下级组织成员可查看；未共享则不可")
    void sharedSopVisibleToDescendantOrgMembers() {
        // OTHER 是组织 10 的成员，组织 10 的路径为 ,5,10,（即组织 5 的下级）
        when(organizationService.isMember(OTHER, ORG_ID)).thenReturn(false);
        when(organizationService.getUserOrganizations(OTHER)).thenReturn(List.of(org(10L, ",5,10,")));

        assertTrue(service.canView(orgSop("sub_shared"), OTHER));
        assertFalse(service.canView(orgSop("private"), OTHER));
    }

    @Test
    @DisplayName("编辑权限：创建者或组织所有者/管理员；普通成员不可编辑")
    void editRequiresOwnerOrOrgAdmin() {
        Sop sop = orgSop("private");
        assertTrue(service.canEdit(sop, OWNER));

        when(organizationService.isAdmin(OTHER, ORG_ID)).thenReturn(true);
        assertTrue(service.canEdit(sop, OTHER));

        when(organizationService.isAdmin(9L, ORG_ID)).thenReturn(false);
        assertFalse(service.canEdit(sop, 9L));
    }

    @Test
    @DisplayName("getVisibleSop：不存在返回 404，无权访问返回 403")
    void getVisibleSopThrowsOnMissingOrForbidden() {
        when(sopMapper.selectById(99L)).thenReturn(null);
        assertThrows(NotFoundException.class, () -> service.getVisibleSop(99L, OWNER));

        Sop sop = personalSop();
        when(sopMapper.selectById(1L)).thenReturn(sop);
        assertThrows(ForbiddenException.class, () -> service.getVisibleSop(1L, OTHER));
        assertSame(sop, service.getVisibleSop(1L, OWNER));
    }

    @Test
    @DisplayName("组织范围：包含直接加入的组织及其全部上级")
    void orgScopeContainsAncestors() {
        when(organizationService.getUserOrganizations(OTHER)).thenReturn(List.of(org(10L, ",1,5,10,")));

        SopAccessService.OrgScope scope = service.getOrgScope(OTHER);

        assertEquals(List.of(10L), scope.getMemberOrgIds());
        assertEquals(3, scope.getVisibleOrgIds().size());
        assertTrue(scope.getVisibleOrgIds().containsAll(List.of(1L, 5L, 10L)));
    }
}
