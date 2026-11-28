package com.biaofan.service.impl;

import com.biaofan.MpTestSupport;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopException;
import com.biaofan.entity.SopExecution;
import com.biaofan.entity.User;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.mapper.SopExceptionMapper;
import com.biaofan.mapper.SopExecutionMapper;
import com.biaofan.mapper.SopMapper;
import com.biaofan.mapper.UserMapper;
import com.biaofan.service.ExecutionScopeService;
import com.biaofan.service.NotificationService;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.WebhookService;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("SOP 异常：上报、处理权限")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SopExceptionServiceImplTest {

    private static final long EXECUTOR = 7L;
    private static final long AUTHOR = 8L;
    private static final long OUTSIDER = 9L;
    private static final long ORG_ID = 5L;
    private static final long EXEC_ID = 55L;
    private static final long SOP_ID = 100L;
    private static final long EX_ID = 66L;

    @Mock private SopExceptionMapper exceptionMapper;
    @Mock private SopExecutionMapper executionMapper;
    @Mock private SopMapper sopMapper;
    @Mock private UserMapper userMapper;
    @Mock private WebhookService webhookService;
    @Mock private NotificationService notificationService;
    @Mock private OrganizationService organizationService;
    @Mock private SopAccessService sopAccessService;
    @Mock private ExecutionScopeService executionScopeService;

    private SopExceptionServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        MpTestSupport.initTableInfo(SopException.class);
    }

    @BeforeEach
    void setUp() {
        service = new SopExceptionServiceImpl(exceptionMapper, executionMapper, sopMapper, userMapper,
                webhookService, notificationService, organizationService, sopAccessService, executionScopeService);
        // 默认：普通用户角色
        when(userMapper.selectById(anyLong())).thenReturn(user("user"));
    }

    private User user(String role) {
        User user = new User();
        user.setRole(role);
        return user;
    }

    private SopExecution execution(String status) {
        SopExecution exec = new SopExecution();
        exec.setId(EXEC_ID);
        exec.setSopId(SOP_ID);
        exec.setExecutorId(EXECUTOR);
        exec.setOrgId(ORG_ID);
        exec.setStatus(status);
        return exec;
    }

    private Sop sop() {
        Sop sop = new Sop();
        sop.setId(SOP_ID);
        sop.setUserId(AUTHOR);
        sop.setOrgId(ORG_ID);
        sop.setTitle("巡检流程");
        return sop;
    }

    private SopException pendingException() {
        SopException ex = new SopException();
        ex.setId(EX_ID);
        ex.setExecutionId(EXEC_ID);
        ex.setReporterId(EXECUTOR);
        ex.setStatus("pending");
        ex.setDescription("设备异响");
        return ex;
    }

    @Test
    @DisplayName("非执行人不能对别人的执行单上报异常")
    void nonExecutorCannotReport() {
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("in_progress"));

        assertThrows(ForbiddenException.class, () -> service.reportException(OUTSIDER, EXEC_ID, "abnormal", "设备异响"));

        verify(executionMapper, never()).updateById(any(SopExecution.class));
        verify(exceptionMapper, never()).insert(any(SopException.class));
    }

    @Test
    @DisplayName("执行人上报：执行单置为异常，并通知 SOP 作者与组织管理员（不含上报人自己）")
    void executorReportNotifiesManagers() {
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("in_progress"));
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop());
        when(organizationService.listAdmins(ORG_ID)).thenReturn(List.of(AUTHOR, 30L, EXECUTOR));

        SopException ex = service.reportException(EXECUTOR, EXEC_ID, "abnormal", "设备异响");

        ArgumentCaptor<SopExecution> execCaptor = ArgumentCaptor.forClass(SopExecution.class);
        verify(executionMapper).updateById(execCaptor.capture());
        assertEquals("abnormal", execCaptor.getValue().getStatus());
        assertEquals("pending", ex.getStatus());
        // 作者与 30 是管理员会被去重，上报人（也是管理员）不通知自己
        verify(notificationService).createAndDispatch(eq(AUTHOR), eq("exception_reported"), anyString(), anyString(), eq("sop"), eq(SOP_ID));
        verify(notificationService).createAndDispatch(eq(30L), eq("exception_reported"), anyString(), anyString(), eq("sop"), eq(SOP_ID));
        verify(notificationService, never()).createAndDispatch(eq(EXECUTOR), anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("上报异常可以带步骤与现场照片；非本站地址会被过滤")
    void reportKeepsStepAndPhotos() {
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("in_progress"));
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop());

        SopException ex = service.reportException(EXECUTOR, EXEC_ID, "abnormal", "设备异响", 3,
                java.util.List.of("/uploads/20261129/a.jpg", "javascript:alert(1)", "/uploads/20261129/a.jpg", ""));

        assertEquals(3, ex.getStepIndex());
        assertEquals("[\"/uploads/20261129/a.jpg\"]", ex.getImageUrls());
    }

    @Test
    @DisplayName("已结束的执行单不能上报异常")
    void finishedExecutionCannotReport() {
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("completed"));

        assertThrows(RuntimeException.class, () -> service.reportException(EXECUTOR, EXEC_ID, "abnormal", "设备异响"));
        verify(exceptionMapper, never()).insert(any(SopException.class));
    }

    @Test
    @DisplayName("与 SOP 无关的用户不能处理异常")
    void outsiderCannotResolve() {
        when(exceptionMapper.selectById(EX_ID)).thenReturn(pendingException());
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("abnormal"));
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop());
        when(sopAccessService.canEdit(any(Sop.class), eq(OUTSIDER))).thenReturn(false);

        assertThrows(ForbiddenException.class, () -> service.resolve(EX_ID, OUTSIDER, "已维修"));
        verify(exceptionMapper, never()).updateById(any(SopException.class));
    }

    @Test
    @DisplayName("SOP 作者处理异常：通知上报人，执行单恢复为进行中")
    void authorResolveResumesExecution() {
        when(exceptionMapper.selectById(EX_ID)).thenReturn(pendingException());
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("abnormal"));
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop());
        when(sopAccessService.canEdit(any(Sop.class), eq(AUTHOR))).thenReturn(true);
        when(exceptionMapper.selectCount(any())).thenReturn(0L);

        service.resolve(EX_ID, AUTHOR, "已维修");

        ArgumentCaptor<SopException> exCaptor = ArgumentCaptor.forClass(SopException.class);
        verify(exceptionMapper).updateById(exCaptor.capture());
        assertEquals("resolved", exCaptor.getValue().getStatus());
        assertEquals(AUTHOR, exCaptor.getValue().getResolvedBy());
        ArgumentCaptor<SopExecution> execCaptor = ArgumentCaptor.forClass(SopExecution.class);
        verify(executionMapper).updateById(execCaptor.capture());
        assertEquals("in_progress", execCaptor.getValue().getStatus());
        verify(notificationService).createAndDispatch(eq(EXECUTOR), eq("exception_resolved"), anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("同一执行单仍有待处理异常时，不恢复执行")
    void executionStaysAbnormalWhileOtherExceptionsPending() {
        when(exceptionMapper.selectById(EX_ID)).thenReturn(pendingException());
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("abnormal"));
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop());
        when(sopAccessService.canEdit(any(Sop.class), eq(AUTHOR))).thenReturn(true);
        when(exceptionMapper.selectCount(any())).thenReturn(1L);

        service.resolve(EX_ID, AUTHOR, "已维修");

        verify(executionMapper, never()).updateById(any(SopExecution.class));
    }

    @Test
    @DisplayName("平台管理员无需是 SOP 管理者即可处理异常")
    void platformAdminCanResolve() {
        when(exceptionMapper.selectById(EX_ID)).thenReturn(pendingException());
        when(userMapper.selectById(OUTSIDER)).thenReturn(user("admin"));
        when(exceptionMapper.selectCount(any())).thenReturn(0L);

        service.resolve(EX_ID, OUTSIDER, "已处理");

        verify(exceptionMapper).updateById(any(SopException.class));
        // 平台管理员不走 SOP 权限判断
        verify(sopAccessService, never()).canEdit(any(), anyLong());
    }

    @Test
    @DisplayName("已处理的异常不能重复处理；处理必须填写说明")
    void resolveGuards() {
        SopException resolved = pendingException();
        resolved.setStatus("resolved");
        when(exceptionMapper.selectById(EX_ID)).thenReturn(resolved);
        assertThrows(RuntimeException.class, () -> service.resolve(EX_ID, AUTHOR, "再来一次"));

        when(exceptionMapper.selectById(EX_ID)).thenReturn(pendingException());
        when(sopAccessService.canEdit(any(Sop.class), eq(AUTHOR))).thenReturn(true);
        assertThrows(RuntimeException.class, () -> service.resolve(EX_ID, AUTHOR, "  "));
    }

    @Test
    @DisplayName("查看异常：上报人、执行人、可处理人可见，其他人 403")
    void getAccessibleChecksPermission() {
        when(exceptionMapper.selectById(EX_ID)).thenReturn(pendingException());
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("abnormal"));
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop());

        // 执行人即上报人
        service.getAccessible(EXECUTOR, EX_ID);

        when(sopAccessService.canEdit(any(Sop.class), eq(AUTHOR))).thenReturn(true);
        service.getAccessible(AUTHOR, EX_ID);

        when(sopAccessService.canEdit(any(Sop.class), eq(OUTSIDER))).thenReturn(false);
        assertThrows(ForbiddenException.class, () -> service.getAccessible(OUTSIDER, EX_ID));
    }
}
