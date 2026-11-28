package com.biaofan.service.impl;

import com.biaofan.MpTestSupport;
import com.biaofan.dto.SopRequest;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopApprovalRecord;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.mapper.OrganizationMapper;
import com.biaofan.mapper.SopApprovalRecordMapper;
import com.biaofan.mapper.SopDraftMapper;
import com.biaofan.mapper.SopExceptionMapper;
import com.biaofan.mapper.SopExecutionMapper;
import com.biaofan.mapper.SopMapper;
import com.biaofan.mapper.SopVersionMapper;
import com.biaofan.mapper.ExecutionStatMapper;
import com.biaofan.mapper.ExecutionStepRecordMapper;
import com.biaofan.mapper.ScheduleTaskMapper;
import com.biaofan.service.NotificationService;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.SopIndexingService;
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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("SOP 服务：读写与审批权限")
@ExtendWith(MockitoExtension.class)
class SopServiceImplTest {

    private static final long AUTHOR = 7L;
    private static final long OTHER = 8L;
    private static final long ORG_ID = 5L;
    private static final long SOP_ID = 100L;

    @Mock private SopMapper sopMapper;
    @Mock private SopVersionMapper versionMapper;
    @Mock private SopExecutionMapper executionMapper;
    @Mock private ExecutionStepRecordMapper stepRecordMapper;
    @Mock private ExecutionStatMapper executionStatMapper;
    @Mock private ScheduleTaskMapper scheduleTaskMapper;
    @Mock private SopDraftMapper draftMapper;
    @Mock private SopExceptionMapper exceptionMapper;
    @Mock private SopApprovalRecordMapper approvalRecordMapper;
    @Mock private OrganizationMapper organizationMapper;
    @Mock private OrganizationService organizationService;
    @Mock private NotificationService notificationService;
    @Mock private WebhookService webhookService;
    @Mock private SopIndexingService sopIndexingService;

    private SopServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        // create / publish 会写版本快照（LambdaUpdateWrapper<SopVersion>）
        MpTestSupport.initTableInfo(com.biaofan.entity.SopVersion.class);
    }

    @BeforeEach
    void setUp() {
        SopAccessService accessService = new SopAccessService(sopMapper, organizationService);
        service = new SopServiceImpl(sopMapper, versionMapper, executionMapper, stepRecordMapper,
                executionStatMapper, scheduleTaskMapper, draftMapper, exceptionMapper, approvalRecordMapper,
                organizationMapper, organizationService, accessService, notificationService, webhookService,
                sopIndexingService, new ObjectMapper());
    }

    private Sop orgSop(String status) {
        Sop sop = new Sop();
        sop.setId(SOP_ID);
        sop.setUserId(AUTHOR);
        sop.setOrgId(ORG_ID);
        sop.setStatus(status);
        sop.setShareScope("private");
        sop.setVersion(2);
        sop.setContent("[]");
        return sop;
    }

    private SopRequest request() {
        SopRequest req = new SopRequest();
        req.setTitle("新标题");
        req.setCategory("daily");
        SopRequest.StepItem step = new SopRequest.StepItem();
        step.setTitle("步骤一");
        req.setContent(List.of(step));
        return req;
    }

    @Test
    @DisplayName("组织 SOP：非成员读取抛出 403")
    void nonMemberCannotReadOrgSop() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(orgSop("published"));
        when(organizationService.isMember(OTHER, ORG_ID)).thenReturn(false);

        ForbiddenException e = assertThrows(ForbiddenException.class, () -> service.getById(SOP_ID, OTHER));

        assertEquals("无权访问该SOP", e.getMessage());
    }

    @Test
    @DisplayName("组织 SOP：成员可以读取，但不能修改")
    void memberCanReadButNotEdit() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(orgSop("draft"));
        when(organizationService.isMember(OTHER, ORG_ID)).thenReturn(true);
        when(organizationService.isAdmin(OTHER, ORG_ID)).thenReturn(false);

        assertEquals(SOP_ID, service.getById(SOP_ID, OTHER).getId());
        assertThrows(ForbiddenException.class, () -> service.update(SOP_ID, OTHER, request()));
        verify(sopMapper, never()).updateById(any(Sop.class));
    }

    @Test
    @DisplayName("已发布的组织 SOP 被普通作者修改：退回草稿并移出知识库索引")
    void authorEditingPublishedOrgSopResetsToDraft() {
        Sop sop = orgSop("published");
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop);
        when(organizationService.isAdmin(AUTHOR, ORG_ID)).thenReturn(false);

        service.update(SOP_ID, AUTHOR, request());

        ArgumentCaptor<Sop> captor = ArgumentCaptor.forClass(Sop.class);
        verify(sopMapper).updateById(captor.capture());
        assertEquals("draft", captor.getValue().getStatus());
        verify(sopIndexingService).unindexSop(SOP_ID);
        verify(sopIndexingService, never()).indexSop(anyLong());
    }

    @Test
    @DisplayName("已发布的组织 SOP 被组织管理员修改：保持发布并更新索引")
    void adminEditingPublishedOrgSopStaysPublished() {
        Sop sop = orgSop("published");
        sop.setUserId(OTHER + 1);
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop);
        when(organizationService.isMember(OTHER, ORG_ID)).thenReturn(true);
        when(organizationService.isAdmin(OTHER, ORG_ID)).thenReturn(true);

        service.update(SOP_ID, OTHER, request());

        ArgumentCaptor<Sop> captor = ArgumentCaptor.forClass(Sop.class);
        verify(sopMapper).updateById(captor.capture());
        assertEquals("published", captor.getValue().getStatus());
        verify(sopIndexingService).indexSop(SOP_ID);
    }

    @Test
    @DisplayName("编辑已发布的个人 SOP：保持发布并生成新版本快照，进行中的执行不受影响")
    void editingPublishedSopCreatesNewVersion() {
        Sop sop = new Sop();
        sop.setId(SOP_ID);
        sop.setUserId(AUTHOR);
        sop.setOrgId(null);
        sop.setStatus("published");
        sop.setVersion(4);
        sop.setContent("[]");
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop);

        service.update(SOP_ID, AUTHOR, request());

        ArgumentCaptor<Sop> sopCaptor = ArgumentCaptor.forClass(Sop.class);
        verify(sopMapper).updateById(sopCaptor.capture());
        assertEquals("published", sopCaptor.getValue().getStatus());
        assertEquals(5, sopCaptor.getValue().getVersion());
        ArgumentCaptor<com.biaofan.entity.SopVersion> versionCaptor =
                ArgumentCaptor.forClass(com.biaofan.entity.SopVersion.class);
        verify(versionMapper).insert(versionCaptor.capture());
        assertEquals(5, versionCaptor.getValue().getVersion());
        assertEquals(1, versionCaptor.getValue().getIsCurrent());
    }

    @Test
    @DisplayName("审核中的 SOP 不允许修改")
    void pendingReviewSopCannotBeEdited() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(orgSop("pending_review"));

        assertThrows(RuntimeException.class, () -> service.update(SOP_ID, AUTHOR, request()));
        verify(sopMapper, never()).updateById(any(Sop.class));
    }

    @Test
    @DisplayName("审批：普通成员（即使作者本人）不能审批，只有组织管理员可以")
    void onlyOrgAdminCanApprove() {
        Sop sop = orgSop("pending_review");
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop);
        when(organizationService.isAdmin(OTHER, ORG_ID)).thenReturn(false);

        assertThrows(ForbiddenException.class, () -> service.approve(SOP_ID, OTHER, "ok"));
        verify(sopMapper, never()).updateById(any(Sop.class));
        verify(notificationService, never()).createAndDispatch(any(), any(), any(), any(), any(), any());

        when(organizationService.isAdmin(AUTHOR, ORG_ID)).thenReturn(true);
        when(approvalRecordMapper.selectOne(any())).thenReturn(new SopApprovalRecord());
        service.approve(SOP_ID, AUTHOR, "ok");
        ArgumentCaptor<Sop> captor = ArgumentCaptor.forClass(Sop.class);
        verify(sopMapper).updateById(captor.capture());
        assertEquals("published", captor.getValue().getStatus());
    }

    @Test
    @DisplayName("创建：非成员不能在组织内创建 SOP")
    void nonMemberCannotCreateInOrg() {
        when(organizationService.isMember(OTHER, ORG_ID)).thenReturn(false);

        assertThrows(ForbiddenException.class, () -> service.create(OTHER, ORG_ID, request()));
        verify(sopMapper, never()).insert(any(Sop.class));
    }

    @Test
    @DisplayName("创建：共享范围只允许 private / sub_shared")
    void createRejectsUnknownShareScope() {
        SopRequest req = request();
        req.setShareScope("public");

        assertThrows(RuntimeException.class, () -> service.create(AUTHOR, null, req));
        verify(sopMapper, never()).insert(any(Sop.class));
    }

    @Test
    @DisplayName("创建：个人 SOP 的共享范围固定为 private")
    void personalSopAlwaysPrivate() {
        SopRequest req = request();
        req.setShareScope("sub_shared");

        service.create(AUTHOR, null, req);

        ArgumentCaptor<Sop> captor = ArgumentCaptor.forClass(Sop.class);
        verify(sopMapper).insert(captor.capture());
        assertEquals("private", captor.getValue().getShareScope());
    }

    @Test
    @DisplayName("删除：只有创建者或组织管理员可以删除")
    void deleteRequiresEditor() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(orgSop("published"));
        when(organizationService.isMember(OTHER, ORG_ID)).thenReturn(true);
        when(organizationService.isAdmin(OTHER, ORG_ID)).thenReturn(false);

        assertThrows(ForbiddenException.class, () -> service.delete(SOP_ID, OTHER));
        verify(sopMapper, never()).deleteById(any(Long.class));
        verify(sopMapper, never()).deleteById(any(Sop.class));
    }

    @Test
    @DisplayName("可见性判断通过 OrganizationService 完成，不直接查询组织表")
    void visibilityGoesThroughOrganizationService() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(orgSop("published"));
        when(organizationService.isMember(OTHER, ORG_ID)).thenReturn(true);

        service.getById(SOP_ID, OTHER);

        verifyNoInteractions(organizationMapper);
    }
}
