package com.biaofan.service.impl;

import com.biaofan.MpTestSupport;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopDispatch;
import com.biaofan.entity.SopExecution;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.mapper.SopDispatchMapper;
import com.biaofan.mapper.SopExecutionMapper;
import com.biaofan.mapper.SopMapper;
import com.biaofan.mapper.UserMapper;
import com.biaofan.service.NotificationService;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.WebhookService;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("SOP 派发：权限与通知")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SopDispatchServiceImplTest {

    private static final long DISPATCHER = 7L;
    private static final long ASSIGNEE = 8L;
    private static final long OUTSIDER = 9L;
    private static final long ORG_ID = 5L;
    private static final long SOP_ID = 100L;

    @Mock private SopDispatchMapper dispatchMapper;
    @Mock private SopMapper sopMapper;
    @Mock private SopExecutionMapper executionMapper;
    @Mock private UserMapper userMapper;
    @Mock private SopAccessService sopAccessService;
    @Mock private OrganizationService organizationService;
    @Mock private NotificationService notificationService;

    @Mock private WebhookService webhookService;

    private SopDispatchServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        MpTestSupport.initTableInfo(SopExecution.class, SopDispatch.class);
    }

    @BeforeEach
    void setUp() {
        service = new SopDispatchServiceImpl(dispatchMapper, sopMapper, executionMapper, userMapper, new ObjectMapper(),
                sopAccessService, organizationService, notificationService, webhookService);
    }

    private Sop sop(Long orgId, String status) {
        Sop sop = new Sop();
        sop.setId(SOP_ID);
        sop.setUserId(DISPATCHER);
        sop.setOrgId(orgId);
        sop.setStatus(status);
        sop.setTitle("周报流程");
        sop.setVersion(3);
        return sop;
    }

    @Test
    @DisplayName("个人 SOP 不能派发")
    void personalSopCannotBeDispatched() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop(null, "published"));

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.batchDispatch(DISPATCHER, List.of(SOP_ID), List.of(ASSIGNEE), null));

        assertTrue(e.getMessage().contains("个人 SOP"), e.getMessage());
        verify(executionMapper, never()).insert(any(SopExecution.class));
    }

    @Test
    @DisplayName("非 SOP 创建者且非组织管理员不能派发")
    void nonEditorCannotDispatch() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop(ORG_ID, "published"));
        when(sopAccessService.canEdit(any(Sop.class), eq(OUTSIDER))).thenReturn(false);

        assertThrows(ForbiddenException.class,
                () -> service.batchDispatch(OUTSIDER, List.of(SOP_ID), List.of(ASSIGNEE), null));
        verify(executionMapper, never()).insert(any(SopExecution.class));
    }

    @Test
    @DisplayName("被指派人必须是该组织成员")
    void assigneeMustBeOrgMember() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop(ORG_ID, "published"));
        when(sopAccessService.canEdit(any(Sop.class), eq(DISPATCHER))).thenReturn(true);
        when(organizationService.isMember(ASSIGNEE, ORG_ID)).thenReturn(false);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.batchDispatch(DISPATCHER, List.of(SOP_ID), List.of(ASSIGNEE), null));

        assertTrue(e.getMessage().contains("不是该组织成员"), e.getMessage());
        verify(executionMapper, never()).insert(any(SopExecution.class));
    }

    @Test
    @DisplayName("派发：执行单带上组织与版本，并通知被指派人")
    void dispatchCreatesExecutionAndNotifies() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop(ORG_ID, "published"));
        when(sopAccessService.canEdit(any(Sop.class), eq(DISPATCHER))).thenReturn(true);
        when(organizationService.isMember(ASSIGNEE, ORG_ID)).thenReturn(true);
        when(executionMapper.selectCount(any())).thenReturn(0L);
        // 模拟数据库生成自增主键
        when(executionMapper.insert(any(SopExecution.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, SopExecution.class).setId(77L);
            return 1;
        });

        List<SopDispatch> results = service.batchDispatch(DISPATCHER, List.of(SOP_ID), List.of(ASSIGNEE), null);

        assertEquals(1, results.size());
        ArgumentCaptor<SopExecution> execCaptor = ArgumentCaptor.forClass(SopExecution.class);
        verify(executionMapper).insert(execCaptor.capture());
        assertEquals(ASSIGNEE, execCaptor.getValue().getExecutorId());
        assertEquals(ORG_ID, execCaptor.getValue().getOrgId());
        assertEquals(3, execCaptor.getValue().getSopVersion());
        assertEquals("pending", execCaptor.getValue().getStatus());
        assertNull(execCaptor.getValue().getDeadline());
        // 派发记录与执行单、被指派人关联
        ArgumentCaptor<SopDispatch> dispatchCaptor = ArgumentCaptor.forClass(SopDispatch.class);
        verify(dispatchMapper).insert(dispatchCaptor.capture());
        assertEquals(77L, dispatchCaptor.getValue().getExecutionId());
        assertEquals(ASSIGNEE, dispatchCaptor.getValue().getAssigneeId());
        // 通知指向新生成的执行单
        verify(notificationService).createAndDispatch(eq(ASSIGNEE), eq("execution_assigned"), any(), any(),
                eq("execution"), eq(77L));
    }

    @Test
    @DisplayName("被指派人已有未完成的同一 SOP 时不重复创建")
    void skipsWhenAssigneeAlreadyHasOngoingExecution() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop(ORG_ID, "published"));
        when(sopAccessService.canEdit(any(Sop.class), eq(DISPATCHER))).thenReturn(true);
        when(organizationService.isMember(ASSIGNEE, ORG_ID)).thenReturn(true);
        when(executionMapper.selectCount(any())).thenReturn(1L);

        List<SopDispatch> results = service.batchDispatch(DISPATCHER, List.of(SOP_ID), List.of(ASSIGNEE), null);

        assertTrue(results.isEmpty());
        verify(executionMapper, never()).insert(any(SopExecution.class));
        verify(notificationService, never()).createAndDispatch(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("派发可以设置截止时间，会写到执行单上")
    void dispatchSetsDeadline() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop(ORG_ID, "published"));
        when(sopAccessService.canEdit(any(Sop.class), eq(DISPATCHER))).thenReturn(true);
        when(organizationService.isMember(ASSIGNEE, ORG_ID)).thenReturn(true);
        when(executionMapper.selectCount(any())).thenReturn(0L);
        java.time.LocalDateTime deadline = java.time.LocalDateTime.now().plusDays(3);

        service.batchDispatch(DISPATCHER, List.of(SOP_ID), List.of(ASSIGNEE), deadline);

        ArgumentCaptor<SopExecution> execCaptor = ArgumentCaptor.forClass(SopExecution.class);
        verify(executionMapper).insert(execCaptor.capture());
        assertEquals(deadline, execCaptor.getValue().getDeadline());
    }

    @Test
    @DisplayName("截止时间早于当前时间时拒绝派发")
    void rejectsPastDeadline() {
        assertThrows(RuntimeException.class, () -> service.batchDispatch(DISPATCHER, List.of(SOP_ID),
                List.of(ASSIGNEE), java.time.LocalDateTime.now().minusMinutes(1)));
        verify(executionMapper, never()).insert(any(SopExecution.class));
    }

    @Test
    @DisplayName("未发布的 SOP 不派发，但会先做权限校验")
    void unpublishedSopIsSkipped() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop(ORG_ID, "draft"));
        when(sopAccessService.canEdit(any(Sop.class), eq(DISPATCHER))).thenReturn(true);

        List<SopDispatch> results = service.batchDispatch(DISPATCHER, List.of(SOP_ID), List.of(ASSIGNEE), null);

        assertTrue(results.isEmpty());
        verify(organizationService, never()).isMember(anyLong(), anyLong());
    }
}
