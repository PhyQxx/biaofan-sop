package com.biaofan.service.impl;

import com.biaofan.MpTestSupport;
import com.biaofan.entity.MarketplaceTemplate;
import com.biaofan.entity.Sop;
import com.biaofan.exception.NotFoundException;
import com.biaofan.mapper.MarketplaceFavoriteMapper;
import com.biaofan.mapper.MarketplaceReviewMapper;
import com.biaofan.mapper.MarketplaceTemplateMapper;
import com.biaofan.mapper.SopMapper;
import com.biaofan.service.MarketplaceService;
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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("模板市场：内容快照")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MarketplaceServiceImplTest {

    private static final String TEMPLATE_ID = "tpl_abc123";
    private static final String CONTENT = "[{\"title\":\"步骤一\",\"description\":\"打扫\"},{\"title\":\"步骤二\"}]";

    @Mock private MarketplaceTemplateMapper templateMapper;
    @Mock private MarketplaceReviewMapper reviewMapper;
    @Mock private MarketplaceFavoriteMapper favoriteMapper;
    @Mock private SopMapper sopMapper;

    private MarketplaceServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        MpTestSupport.initTableInfo(MarketplaceTemplate.class);
    }

    @BeforeEach
    void setUp() {
        service = new MarketplaceServiceImpl(templateMapper, reviewMapper, favoriteMapper, sopMapper, new ObjectMapper());
    }

    private MarketplaceTemplate template(String content) {
        MarketplaceTemplate tpl = new MarketplaceTemplate();
        tpl.setId(1L);
        tpl.setTemplateId(TEMPLATE_ID);
        tpl.setSopId("100");
        tpl.setTitle("日常巡检");
        tpl.setStatus("approved");
        tpl.setContent(content);
        return tpl;
    }

    private Sop sop() {
        Sop sop = new Sop();
        sop.setId(100L);
        sop.setUserId(7L);
        sop.setVersion(4);
        sop.setContent(CONTENT);
        return sop;
    }

    @Test
    @DisplayName("审核通过时固化 SOP 的内容、版本与步骤数")
    void approvalSnapshotsContent() {
        when(templateMapper.selectOne(any())).thenReturn(template(null));
        when(sopMapper.selectById("100")).thenReturn(sop());

        service.auditTemplate(TEMPLATE_ID, "9", "approved", null);

        ArgumentCaptor<com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<MarketplaceTemplate>> captor =
                ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper.class);
        verify(templateMapper, org.mockito.Mockito.times(2)).update(any(), captor.capture());
        String sql = captor.getAllValues().get(1).getSqlSet();
        assertTrue(sql.contains("content"), sql);
        assertTrue(sql.contains("sop_version"), sql);
        assertTrue(sql.contains("step_count"), sql);
    }

    @Test
    @DisplayName("原 SOP 已被删除时不能上架")
    void cannotApproveWhenSopMissing() {
        when(templateMapper.selectOne(any())).thenReturn(template(null));
        when(sopMapper.selectById("100")).thenReturn(null);

        assertThrows(NotFoundException.class, () -> service.auditTemplate(TEMPLATE_ID, "9", "approved", null));
        verify(templateMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("使用模板时复制的是快照内容，而不是原 SOP 的当前内容")
    void useTemplateCopiesSnapshot() {
        Sop edited = sop();
        edited.setContent("[{\"title\":\"被改过的步骤\"}]");
        when(templateMapper.selectOne(any())).thenReturn(template(CONTENT));
        when(sopMapper.selectById("100")).thenReturn(edited);

        service.useTemplate(TEMPLATE_ID, "8", "我的巡检");

        ArgumentCaptor<Sop> captor = ArgumentCaptor.forClass(Sop.class);
        verify(sopMapper).insert(captor.capture());
        assertEquals(CONTENT, captor.getValue().getContent());
        assertEquals(8L, captor.getValue().getUserId());
    }

    @Test
    @DisplayName("步骤预览取快照；快照功能上线前上架的模板回退为原 SOP 内容")
    void stepsComeFromSnapshotWithFallback() {
        when(templateMapper.selectOne(any())).thenReturn(template(CONTENT));
        List<Map<String, Object>> steps = service.getTemplateSteps(TEMPLATE_ID);
        assertEquals(2, steps.size());
        assertEquals("步骤一", steps.get(0).get("title"));
        assertEquals(1, steps.get(0).get("stepOrder"));
        // 回退时不去读 SOP
        verify(sopMapper, never()).selectById(any());

        when(templateMapper.selectOne(any())).thenReturn(template(null));
        when(sopMapper.selectById("100")).thenReturn(sop());
        assertEquals(2, service.getTemplateSteps(TEMPLATE_ID).size());
    }

    @Test
    @DisplayName("审核状态只允许 approved / rejected")
    void rejectsUnknownAuditStatus() {
        when(templateMapper.selectOne(any())).thenReturn(template(null));
        assertThrows(RuntimeException.class, () -> service.auditTemplate(TEMPLATE_ID, "9", "online", null));
        // 状态非法时不做任何更新
        verify(templateMapper, never()).update(any(), any());
    }
}
