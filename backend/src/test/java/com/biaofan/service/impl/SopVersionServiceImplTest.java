package com.biaofan.service.impl;

import com.biaofan.MpTestSupport;
import com.biaofan.entity.Sop;
import com.biaofan.entity.SopVersion;
import com.biaofan.mapper.SopMapper;
import com.biaofan.mapper.SopVersionMapper;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.SopIndexingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("SOP 版本：按固化版本取内容")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SopVersionServiceImplTest {

    private static final long SOP_ID = 100L;

    @Mock private SopVersionMapper versionMapper;
    @Mock private SopMapper sopMapper;
    @Mock private SopAccessService sopAccessService;
    @Mock private OrganizationService organizationService;
    @Mock private SopIndexingService sopIndexingService;

    private SopVersionServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        MpTestSupport.initTableInfo(SopVersion.class);
    }

    @BeforeEach
    void setUp() {
        service = new SopVersionServiceImpl(versionMapper, sopMapper, new ObjectMapper(),
                sopAccessService, organizationService, sopIndexingService);
    }

    private Sop currentSop() {
        Sop sop = new Sop();
        sop.setId(SOP_ID);
        sop.setTitle("巡检流程");
        sop.setContent("[{\"title\":\"当前内容\"}]");
        return sop;
    }

    @Test
    @DisplayName("有固化版本时返回版本快照")
    void prefersSnapshot() {
        SopVersion snapshot = new SopVersion();
        snapshot.setContent("[{\"title\":\"版本3的内容\"}]");
        when(versionMapper.selectOne(any())).thenReturn(snapshot);

        assertEquals("[{\"title\":\"版本3的内容\"}]", service.resolveContent(SOP_ID, 3));
        // 命中快照时不再查 SOP 当前内容
        verify(sopMapper, never()).selectById(any(Long.class));
    }

    @Test
    @DisplayName("没有固化版本（历史数据）时回退为 SOP 当前内容")
    void fallsBackToCurrentContent() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(currentSop());

        assertEquals("[{\"title\":\"当前内容\"}]", service.resolveContent(SOP_ID, null));
        verify(versionMapper, never()).selectOne(any());
    }

    @Test
    @DisplayName("快照缺失时也回退为 SOP 当前内容")
    void fallsBackWhenSnapshotMissing() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(currentSop());

        assertEquals("[{\"title\":\"当前内容\"}]", service.resolveContent(SOP_ID, 9));
    }

    @Test
    @DisplayName("执行页用的 SOP：内容替换为固化版本，标题等保持当前值")
    void sopAtVersionReplacesContentOnly() {
        when(sopMapper.selectById(SOP_ID)).thenReturn(currentSop());
        SopVersion snapshot = new SopVersion();
        snapshot.setContent("[]");
        when(versionMapper.selectOne(any())).thenReturn(snapshot);

        Sop sop = service.getSopAtVersion(SOP_ID, 3);

        assertEquals("巡检流程", sop.getTitle());
        assertEquals("[]", sop.getContent());
    }

    private void stubVersions(String oldContent, String newContent) {
        SopVersion oldVer = new SopVersion();
        oldVer.setContent(oldContent);
        SopVersion newVer = new SopVersion();
        newVer.setContent(newContent);
        when(versionMapper.selectOne(any())).thenReturn(oldVer, newVer);
    }

    private List<String> types(com.biaofan.dto.SopDiff diff) {
        return diff.getSteps().stream().map(step -> step.getType()).toList();
    }

    @Test
    @DisplayName("对比：开头插入一步时，只有新步骤算新增，其余保持不变")
    void diffTreatsInsertedStepAsSingleAddition() {
        stubVersions(
                "[{\"title\":\"A\"},{\"title\":\"B\"},{\"title\":\"C\"}]",
                "[{\"title\":\"新\"},{\"title\":\"A\"},{\"title\":\"B\"},{\"title\":\"C\"}]");

        com.biaofan.dto.SopDiff diff = service.getDiff(SOP_ID, 1, 2);

        assertEquals(List.of("added", "unchanged", "unchanged", "unchanged"), types(diff));
        // 步骤 A 在旧版本是第 1 步、新版本是第 2 步（下标从 0 开始），仍然被识别为同一步
        assertEquals(1, diff.getSteps().get(1).getNewIndex());
        assertEquals(0, diff.getSteps().get(1).getOldIndex());
        assertEquals(2, diff.getSteps().get(2).getNewIndex());
    }

    @Test
    @DisplayName("对比：删除一步时只标记一条删除")
    void diffTreatsDeletedStepAsSingleRemoval() {
        stubVersions(
                "[{\"title\":\"A\"},{\"title\":\"B\"},{\"title\":\"C\"}]",
                "[{\"title\":\"A\"},{\"title\":\"C\"}]");

        assertEquals(List.of("unchanged", "removed", "unchanged"), types(service.getDiff(SOP_ID, 1, 2)));
    }

    @Test
    @DisplayName("对比：同一步骤的说明、时长、检查项变化都算修改并列出明细")
    void diffReportsModifiedStepDetails() {
        stubVersions(
                "[{\"title\":\"A\",\"description\":\"旧说明\",\"duration\":10,\"checkItems\":[\"x\",\"y\"]}]",
                "[{\"title\":\"A\",\"description\":\"新说明\",\"duration\":15,\"checkItems\":[\"y\",\"z\"]}]");

        com.biaofan.dto.SopDiff.StepDiff step = service.getDiff(SOP_ID, 1, 2).getSteps().get(0);

        assertEquals("modified", step.getType());
        assertEquals(true, step.getDescription().getChanged());
        assertEquals("旧说明", step.getDescription().getOldVal());
        assertEquals(true, step.getDuration().getChanged());
        assertEquals("10", step.getDuration().getOldVal());
        assertEquals(List.of("z"), step.getAddedCheckItems());
        assertEquals(List.of("x"), step.getRemovedCheckItems());
    }

    @Test
    @DisplayName("对比：版本内容为空或不是数组时按空步骤处理，不抛异常")
    void diffHandlesEmptyContent() {
        stubVersions(null, "[{\"title\":\"A\"}]");

        assertEquals(List.of("added"), types(service.getDiff(SOP_ID, 1, 2)));
    }

    @Test
    @DisplayName("SOP 不存在时返回 null")
    void returnsNullWhenSopMissing() {
        assertNull(service.getSopAtVersion(404L, null));
        assertNull(service.resolveContent(404L, null));
    }
}
