package com.biaofan.service;

import com.biaofan.MpTestSupport;
import com.biaofan.entity.SopExecution;
import com.biaofan.exception.ForbiddenException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("执行记录可见范围")
@ExtendWith(MockitoExtension.class)
class ExecutionScopeServiceTest {

    private static final long USER = 7L;

    @Mock
    private OrganizationService organizationService;

    private ExecutionScopeService service;

    @BeforeAll
    static void initTableInfo() {
        MpTestSupport.initTableInfo(SopExecution.class);
    }

    @Test
    @DisplayName("我的范围：自己执行的 + 自己创建的 SOP 的 + 自己管理的组织内的")
    void mineIncludesOwnExecutionsAndManagedSops() {
        service = new ExecutionScopeService(organizationService);
        when(organizationService.listAdminOrgIds(USER)).thenReturn(List.of(3L, 4L));

        String sql = service.mine(USER).query().getSqlSegment();

        assertTrue(sql.contains("executor_id ="), sql);
        assertTrue(sql.contains("SELECT id FROM sop WHERE user_id = 7 OR org_id IN (3,4)"), sql);
    }

    @Test
    @DisplayName("不是任何组织管理员时不带组织条件")
    void mineWithoutAdminOrgs() {
        service = new ExecutionScopeService(organizationService);
        when(organizationService.listAdminOrgIds(USER)).thenReturn(Collections.emptyList());

        String sql = service.mine(USER).query().getSqlSegment();

        assertTrue(sql.contains("SELECT id FROM sop WHERE user_id = 7)"), sql);
        assertFalse(sql.contains("org_id IN"), sql);
    }

    @Test
    @DisplayName("组织范围：成员只看该组织 SOP 的执行记录，且可重复构造查询")
    void orgScopeForMembersCanBeReused() {
        service = new ExecutionScopeService(organizationService);
        when(organizationService.isMember(USER, 5L)).thenReturn(true);

        ExecutionScopeService.Scope scope = service.resolve(USER, 5L);
        String sql = scope.query().getSqlSegment();
        String sqlAgain = scope.query().getSqlSegment();

        assertTrue(sql.contains("SELECT id FROM sop WHERE org_id = 5"), sql);
        // 组织范围不附带"自己执行的"条件
        assertFalse(sql.contains("executor_id"), sql);
        assertTrue(sql.equals(sqlAgain), "同一范围应能重复构造相同的条件");
        // 成员身份只在解析范围时校验一次
        verify(organizationService).isMember(USER, 5L);
    }

    @Test
    @DisplayName("组织范围：非成员抛出 403")
    void orgScopeRejectsNonMember() {
        service = new ExecutionScopeService(organizationService);
        when(organizationService.isMember(USER, 5L)).thenReturn(false);

        assertThrows(ForbiddenException.class, () -> service.ofOrg(USER, 5L));
        assertThrows(ForbiddenException.class, () -> service.resolve(USER, 5L));
    }

    @Test
    @DisplayName("未指定组织时取我的范围，不校验成员身份")
    void resolveWithoutOrgUsesMineScope() {
        service = new ExecutionScopeService(organizationService);
        when(organizationService.listAdminOrgIds(USER)).thenReturn(Collections.emptyList());

        String sql = service.resolve(USER, null).query().getSqlSegment();

        assertTrue(sql.contains("executor_id ="), sql);
        verify(organizationService, never()).isMember(anyLong(), anyLong());
    }

    @Test
    @DisplayName("可管理范围子查询：SOP 创建者或所在组织管理员")
    void manageableSubQuery() {
        service = new ExecutionScopeService(organizationService);
        when(organizationService.listAdminOrgIds(USER)).thenReturn(List.of(3L));

        String subQuery = service.manageableExecutionSubQuery(USER);

        assertTrue(subQuery.equals(
                "SELECT id FROM sop_execution WHERE sop_id IN (SELECT id FROM sop WHERE user_id = 7 OR org_id IN (3))"), subQuery);
    }
}
