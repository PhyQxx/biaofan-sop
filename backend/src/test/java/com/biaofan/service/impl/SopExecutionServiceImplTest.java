package com.biaofan.service.impl;

import com.biaofan.MpTestSupport;
import com.biaofan.entity.ExecutionStepRecord;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopExecution;
import com.biaofan.exception.ForbiddenException;
import com.biaofan.mapper.ExecutionStepRecordMapper;
import com.biaofan.mapper.SopExecutionMapper;
import com.biaofan.mapper.SopMapper;
import com.biaofan.service.GamificationService;
import com.biaofan.service.NotificationService;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.StepImageVerificationService;
import com.biaofan.service.SopVersionService;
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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("SOP 执行服务：权限、顺序、结束语义")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SopExecutionServiceImplTest {

    private static final long USER = 7L;
    private static final long OTHER = 8L;
    private static final long EXEC_ID = 55L;
    private static final long SOP_ID = 100L;

    /** 三个步骤的 SOP 内容 */
    private static final String THREE_STEPS =
            "[{\"title\":\"步骤一\",\"description\":\"a\"},{\"title\":\"步骤二\",\"description\":\"b\"},{\"title\":\"步骤三\",\"description\":\"c\"}]";

    @Mock private SopExecutionMapper executionMapper;
    @Mock private SopMapper sopMapper;
    @Mock private ExecutionStepRecordMapper stepRecordMapper;
    @Mock private NotificationService notificationService;
    @Mock private GamificationService gamificationService;
    @Mock private StepImageVerificationService stepImageVerificationService;
    @Mock private com.biaofan.service.OrganizationService organizationService;
    @Mock private SopAccessService sopAccessService;
    @Mock private SopVersionService versionService;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOperations;

    private SopExecutionServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        MpTestSupport.initTableInfo(SopExecution.class, ExecutionStepRecord.class);
    }

    @BeforeEach
    void setUp() {
        service = new SopExecutionServiceImpl(executionMapper, sopMapper, stepRecordMapper,
                notificationService, gamificationService, new ObjectMapper(), sopAccessService,
                versionService, stepImageVerificationService, organizationService);
        ReflectionTestUtils.setField(service, "redisTemplate", redisTemplate);
        // 默认：固化版本的内容与 SOP 当前内容一致
        when(versionService.resolveContent(anyLong(), any())).thenReturn(THREE_STEPS);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any())).thenReturn(true);
    }

    private SopExecution execution(String status, int currentStep) {
        SopExecution exec = new SopExecution();
        exec.setId(EXEC_ID);
        exec.setSopId(SOP_ID);
        exec.setExecutorId(USER);
        exec.setStatus(status);
        exec.setCurrentStep(currentStep);
        return exec;
    }

    private Sop publishedSop() {
        Sop sop = new Sop();
        sop.setId(SOP_ID);
        sop.setTitle("测试SOP");
        sop.setStatus("published");
        sop.setContent(THREE_STEPS);
        return sop;
    }

    @Test
    @DisplayName("开始执行：对 SOP 不可见的用户不能发起执行")
    void startRejectsUserWithoutAccess() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(publishedSop());
        when(sopAccessService.canView(any(Sop.class), eq(OTHER))).thenReturn(false);

        assertThrows(ForbiddenException.class, () -> service.startExecution(OTHER, SOP_ID));
        verify(executionMapper, never()).insert(any(SopExecution.class));
    }

    @Test
    @DisplayName("开始执行：可见用户创建待激活的执行单，并带上 SOP 的组织")
    void startCreatesPendingExecution() {
        Sop sop = publishedSop();
        sop.setOrgId(5L);
        when(sopMapper.selectById(SOP_ID)).thenReturn(sop);
        when(sopAccessService.canView(sop, USER)).thenReturn(true);

        SopExecution exec = service.startExecution(USER, SOP_ID);

        assertEquals("pending", exec.getStatus());
        assertEquals(5L, exec.getOrgId());
        verify(executionMapper).insert(exec);
    }

    @Test
    @DisplayName("完成步骤：不能跳步，也不能重复完成之前的步骤")
    void completeStepEnforcesOrder() {
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("in_progress", 2));
        when(sopMapper.selectById(SOP_ID)).thenReturn(publishedSop());
        when(stepRecordMapper.selectOne(any())).thenReturn(null);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.completeStep(USER, EXEC_ID, 1, "", null, null, null));

        assertEquals("请按顺序完成步骤", e.getMessage());
        verify(stepRecordMapper, never()).insert(any(ExecutionStepRecord.class));
    }

    @Test
    @DisplayName("完成步骤：按顺序完成中间步骤后，当前步前进且不发奖")
    void completeStepAdvances() {
        SopExecution exec = execution("in_progress", 2);
        when(executionMapper.selectById(EXEC_ID)).thenReturn(exec);
        when(sopMapper.selectById(SOP_ID)).thenReturn(publishedSop());
        when(stepRecordMapper.selectOne(any())).thenReturn(null);

        boolean completed = service.completeStep(USER, EXEC_ID, 2, "备注", Map.of("k", "v"), null, null);

        assertEquals(false, completed);
        ArgumentCaptor<ExecutionStepRecord> recordCaptor = ArgumentCaptor.forClass(ExecutionStepRecord.class);
        verify(stepRecordMapper).insert(recordCaptor.capture());
        assertEquals(2, recordCaptor.getValue().getStepIndex());
        assertEquals("步骤二", recordCaptor.getValue().getStepTitle());
        assertEquals("备注", recordCaptor.getValue().getNotes());
        assertEquals(3, exec.getCurrentStep());
        verify(gamificationService, never()).onExecutionCompleted(anyLong(), any(), anyLong());
    }

    @Test
    @DisplayName("完成步骤：最后一步完成后才发奖，且只发一次")
    void completingLastStepAwardsOnce() {
        SopExecution exec = execution("in_progress", 3);
        when(executionMapper.selectById(EXEC_ID)).thenReturn(exec);
        when(sopMapper.selectById(SOP_ID)).thenReturn(publishedSop());
        when(stepRecordMapper.selectOne(any())).thenReturn(null);

        boolean completed = service.completeStep(USER, EXEC_ID, 3, "", null, null, null);

        assertEquals(true, completed);
        assertEquals("completed", exec.getStatus());
        verify(gamificationService).onExecutionCompleted(USER, null, SOP_ID);

        // 再次调用 finish 不会重复发奖
        service.finishExecution(USER, EXEC_ID);
        verify(gamificationService).onExecutionCompleted(USER, null, SOP_ID);
    }

    @Test
    @DisplayName("结束执行：已结束的执行单重复调用不产生任何变更")
    void finishIsIdempotent() {
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("completed", 3));

        service.finishExecution(USER, EXEC_ID);

        verify(executionMapper, never()).updateById(any(SopExecution.class));
        verify(gamificationService, never()).onExecutionCompleted(anyLong(), any(), anyLong());
        verify(notificationService, never()).createAndDispatch(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("结束执行：步骤未全部完成时记为已终止，不发奖")
    void finishWithIncompleteStepsCancelsWithoutAward() {
        SopExecution exec = execution("in_progress", 2);
        when(executionMapper.selectById(EXEC_ID)).thenReturn(exec);
        when(sopMapper.selectById(SOP_ID)).thenReturn(publishedSop());
        when(stepRecordMapper.selectCount(any())).thenReturn(1L);

        service.finishExecution(USER, EXEC_ID);

        ArgumentCaptor<SopExecution> captor = ArgumentCaptor.forClass(SopExecution.class);
        verify(executionMapper).updateById(captor.capture());
        assertEquals("cancelled", captor.getValue().getStatus());
        verify(gamificationService, never()).onExecutionCompleted(anyLong(), any(), anyLong());
    }

    @Test
    @DisplayName("结束执行：步骤已全部完成时记为完成并发奖")
    void finishWithAllStepsDoneAwards() {
        SopExecution exec = execution("in_progress", 3);
        when(executionMapper.selectById(EXEC_ID)).thenReturn(exec);
        when(sopMapper.selectById(SOP_ID)).thenReturn(publishedSop());
        when(stepRecordMapper.selectCount(any())).thenReturn(3L);

        service.finishExecution(USER, EXEC_ID);

        ArgumentCaptor<SopExecution> captor = ArgumentCaptor.forClass(SopExecution.class);
        verify(executionMapper).updateById(captor.capture());
        assertEquals("completed", captor.getValue().getStatus());
        verify(gamificationService).onExecutionCompleted(USER, null, SOP_ID);
    }

    @Test
    @DisplayName("撤销上一步：被撤销的步骤重新成为当前步骤")
    void undoMakesUndoneStepCurrent() {
        SopExecution exec = execution("in_progress", 3);
        when(executionMapper.selectById(EXEC_ID)).thenReturn(exec);
        ExecutionStepRecord last = new ExecutionStepRecord();
        last.setId(900L);
        last.setStepIndex(2);
        when(stepRecordMapper.selectOne(any())).thenReturn(last);

        int undone = service.undoLastStep(USER, EXEC_ID);

        assertEquals(2, undone);
        assertEquals(2, exec.getCurrentStep());
        verify(stepRecordMapper).deleteById(900L);
    }

    @Test
    @DisplayName("步骤以开始执行时固化的版本为准：SOP 之后被改了也不影响进行中的执行")
    void stepsComeFromPinnedVersion() {
        SopExecution exec = execution("in_progress", 2);
        exec.setSopVersion(3);
        when(executionMapper.selectById(EXEC_ID)).thenReturn(exec);
        // SOP 当前内容已经变成 2 个步骤，但执行单固化的是 3 个步骤的版本
        Sop edited = publishedSop();
        edited.setContent("[{\"title\":\"新步骤一\"},{\"title\":\"新步骤二\"}]");
        when(sopMapper.selectById(SOP_ID)).thenReturn(edited);
        when(versionService.resolveContent(SOP_ID, 3)).thenReturn(THREE_STEPS);
        when(stepRecordMapper.selectOne(any())).thenReturn(null);

        // 固化版本的步骤 2 仍然可以完成
        boolean completed = service.completeStep(USER, EXEC_ID, 2, "", null, null, null);

        assertEquals(false, completed);
        assertEquals(3, service.getStepCount(EXEC_ID));
        // completeStep 与 getStepCount 各取一次固化版本
        verify(versionService, times(2)).resolveContent(SOP_ID, 3);
    }

    @Test
    @DisplayName("执行页拿到的 SOP 内容是固化版本")
    void executionSopUsesPinnedContent() {
        SopExecution exec = execution("in_progress", 1);
        exec.setSopVersion(3);
        when(executionMapper.selectById(EXEC_ID)).thenReturn(exec);
        Sop pinned = publishedSop();
        pinned.setContent("[]");
        when(versionService.getSopAtVersion(SOP_ID, 3)).thenReturn(pinned);

        assertEquals("[]", service.getExecutionSop(EXEC_ID).getContent());
    }

    @Test
    @DisplayName("非执行人不能操作别人的执行单")
    void otherUsersCannotOperate() {
        when(executionMapper.selectById(EXEC_ID)).thenReturn(execution("in_progress", 2));

        assertThrows(ForbiddenException.class, () -> service.completeStep(OTHER, EXEC_ID, 2, "", null, null, null));
        assertThrows(ForbiddenException.class, () -> service.finishExecution(OTHER, EXEC_ID));
        assertThrows(ForbiddenException.class, () -> service.undoLastStep(OTHER, EXEC_ID));
    }

    @Test
    @DisplayName("空内容的 SOP：结束执行不会误判为已完成")
    void emptySopNeverCountsAsCompleted() {
        SopExecution exec = execution("in_progress", 1);
        when(executionMapper.selectById(EXEC_ID)).thenReturn(exec);
        Sop empty = publishedSop();
        empty.setContent(null);
        when(sopMapper.selectById(SOP_ID)).thenReturn(empty);
        when(stepRecordMapper.selectCount(any())).thenReturn(0L);

        service.finishExecution(USER, EXEC_ID);

        ArgumentCaptor<SopExecution> captor = ArgumentCaptor.forClass(SopExecution.class);
        verify(executionMapper).updateById(captor.capture());
        assertEquals("cancelled", captor.getValue().getStatus());
    }
}
