package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.entity.*;
import com.biaofan.exception.NotFoundException;
import com.biaofan.mapper.*;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.SopIndexingService;
import com.biaofan.service.SopVersionService;
import com.biaofan.dto.SopDiff;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * SOP版本服务实现类
 * 管理SOP的版本历史，支持版本查询和回滚操作
 */
@Service
@RequiredArgsConstructor
public class SopVersionServiceImpl implements SopVersionService {

    private final SopVersionMapper versionMapper;
    private final SopMapper sopMapper;
    private final ObjectMapper objectMapper;
    private final SopAccessService sopAccessService;
    private final OrganizationService organizationService;
    private final SopIndexingService sopIndexingService;
    private static final Logger log = LoggerFactory.getLogger(SopVersionServiceImpl.class);

    @Override
    public List<SopVersion> getVersions(Long sopId) {
        return versionMapper.selectList(
            new LambdaQueryWrapper<SopVersion>()
                .eq(SopVersion::getSopId, sopId)
                .orderByDesc(SopVersion::getVersion)
        );
    }

    @Override
    public SopVersion getVersion(Long sopId, Integer version) {
        SopVersion v = versionMapper.selectOne(
            new LambdaQueryWrapper<SopVersion>()
                .eq(SopVersion::getSopId, sopId)
                .eq(SopVersion::getVersion, version)
        );
        if (v == null) throw new NotFoundException("版本不存在");
        return v;
    }

    @Override
    public String getContentAtVersion(Long sopId, Integer version) {
        if (sopId == null || version == null) return null;
        SopVersion v = versionMapper.selectOne(
            new LambdaQueryWrapper<SopVersion>()
                .eq(SopVersion::getSopId, sopId)
                .eq(SopVersion::getVersion, version)
        );
        return v != null ? v.getContent() : null;
    }

    @Override
    public String resolveContent(Long sopId, Integer version) {
        if (version != null) {
            String snapshot = getContentAtVersion(sopId, version);
            if (snapshot != null && !snapshot.isBlank()) {
                return snapshot;
            }
        }
        // 没有固化版本（历史数据）或快照缺失时，回退为 SOP 当前内容
        Sop sop = sopMapper.selectById(sopId);
        return sop != null ? sop.getContent() : null;
    }

    @Override
    public Sop getSopAtVersion(Long sopId, Integer version) {
        Sop sop = sopMapper.selectById(sopId);
        if (sop == null) return null;
        String snapshot = version != null ? getContentAtVersion(sopId, version) : null;
        if (snapshot != null && !snapshot.isBlank()) {
            sop.setContent(snapshot);
        }
        return sop;
    }

    @Override
    @Transactional
    public void rollback(Long sopId, Long userId, Integer targetVersion) {
        Sop sop = sopMapper.selectById(sopId);
        if (sop == null) throw new NotFoundException("SOP不存在");
        sopAccessService.assertCanEdit(sop, userId);
        SopVersion target = getVersion(sopId, targetVersion);

        // 回滚生成新版本：版本号在当前版本基础上递增，内容取目标版本
        boolean wasPublished = "published".equals(sop.getStatus());
        sop.setContent(target.getContent());
        sop.setVersion(sop.getVersion() == null ? 1 : sop.getVersion() + 1);
        if (wasPublished && sop.getOrgId() != null && !organizationService.isAdmin(userId, sop.getOrgId())) {
            // 与编辑一致：普通成员改动已发布的组织 SOP 需重新审核
            sop.setStatus("draft");
        }
        sop.setUpdatedAt(LocalDateTime.now());
        sopMapper.updateById(sop);

        saveVersionSnapshot(sop, userId, "回滚至v" + targetVersion);

        if ("published".equals(sop.getStatus())) {
            sopIndexingService.indexSop(sopId);
        } else if (wasPublished) {
            sopIndexingService.unindexSop(sopId);
        }
    }

    /**
     * 对比两个版本
     * <p>以步骤标题为基准做最长公共子序列匹配：标题相同但内容不同的算"修改"，
     * 避免开头插入一步导致后面所有步骤都被判为修改。
     * 版本快照只保存步骤内容，因此不比较 SOP 的标题与描述。
     */
    @Override
    public SopDiff getDiff(Long sopId, Integer v1, Integer v2) {
        SopVersion oldVer = getVersion(sopId, v1);
        SopVersion newVer = getVersion(sopId, v2);
        List<JsonNode> oldSteps = parseSteps(oldVer.getContent());
        List<JsonNode> newSteps = parseSteps(newVer.getContent());

        // lcs[i][j]：旧版本第 i 步起、新版本第 j 步起的最长公共子序列长度
        int[][] lcs = new int[oldSteps.size() + 1][newSteps.size() + 1];
        for (int i = oldSteps.size() - 1; i >= 0; i--) {
            for (int j = newSteps.size() - 1; j >= 0; j--) {
                lcs[i][j] = titleOf(oldSteps.get(i)).equals(titleOf(newSteps.get(j)))
                        ? lcs[i + 1][j + 1] + 1
                        : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }

        List<SopDiff.StepDiff> diffs = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < oldSteps.size() && j < newSteps.size()) {
            if (titleOf(oldSteps.get(i)).equals(titleOf(newSteps.get(j)))) {
                diffs.add(compareStep(oldSteps.get(i), newSteps.get(j), i, j));
                i++;
                j++;
            } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
                diffs.add(SopDiff.StepDiff.builder()
                        .type("removed")
                        .oldIndex(i)
                        .title(new SopDiff.PropertyDiff(titleOf(oldSteps.get(i)), null, true))
                        .description(new SopDiff.PropertyDiff(textOf(oldSteps.get(i), "description"), null, true))
                        .build());
                i++;
            } else {
                diffs.add(SopDiff.StepDiff.builder()
                        .type("added")
                        .newIndex(j)
                        .title(new SopDiff.PropertyDiff(null, titleOf(newSteps.get(j)), true))
                        .description(new SopDiff.PropertyDiff(null, textOf(newSteps.get(j), "description"), true))
                        .build());
                j++;
            }
        }
        while (i < oldSteps.size()) {
            diffs.add(SopDiff.StepDiff.builder()
                    .type("removed")
                    .oldIndex(i)
                    .title(new SopDiff.PropertyDiff(titleOf(oldSteps.get(i)), null, true))
                    .description(new SopDiff.PropertyDiff(textOf(oldSteps.get(i), "description"), null, true))
                    .build());
            i++;
        }
        while (j < newSteps.size()) {
            diffs.add(SopDiff.StepDiff.builder()
                    .type("added")
                    .newIndex(j)
                    .title(new SopDiff.PropertyDiff(null, titleOf(newSteps.get(j)), true))
                    .description(new SopDiff.PropertyDiff(null, textOf(newSteps.get(j), "description"), true))
                    .build());
            j++;
        }

        return SopDiff.builder().v1(v1).v2(v2).steps(diffs).build();
    }

    /** 标题相同的两个步骤：内容完全一致算未变化，否则算修改，并列出具体变化 */
    private SopDiff.StepDiff compareStep(JsonNode oldStep, JsonNode newStep, int oldIndex, int newIndex) {
        String oldDesc = textOf(oldStep, "description");
        String newDesc = textOf(newStep, "description");
        String oldDuration = textOf(oldStep, "duration");
        String newDuration = textOf(newStep, "duration");
        boolean descChanged = !oldDesc.equals(newDesc);
        boolean durationChanged = !oldDuration.equals(newDuration);

        Set<String> oldChecks = checkItemsOf(oldStep);
        Set<String> newChecks = checkItemsOf(newStep);
        Set<String> addedChecks = new LinkedHashSet<>(newChecks);
        addedChecks.removeAll(oldChecks);
        Set<String> removedChecks = new LinkedHashSet<>(oldChecks);
        removedChecks.removeAll(newChecks);

        return SopDiff.StepDiff.builder()
                .type(oldStep.equals(newStep) ? "unchanged" : "modified")
                .oldIndex(oldIndex)
                .newIndex(newIndex)
                .title(new SopDiff.PropertyDiff(titleOf(oldStep), titleOf(newStep), false))
                .description(new SopDiff.PropertyDiff(oldDesc, newDesc, descChanged))
                .duration(new SopDiff.PropertyDiff(oldDuration, newDuration, durationChanged))
                .addedCheckItems(new ArrayList<>(addedChecks))
                .removedCheckItems(new ArrayList<>(removedChecks))
                .build();
    }

    /** 版本内容解析为步骤列表；内容为空或不是数组时返回空列表 */
    private List<JsonNode> parseSteps(String content) {
        List<JsonNode> steps = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return steps;
        }
        try {
            JsonNode root = objectMapper.readTree(content);
            if (root != null && root.isArray()) {
                root.forEach(steps::add);
            }
        } catch (Exception e) {
            log.warn("版本内容解析失败，按空步骤处理: {}", e.getMessage());
        }
        return steps;
    }

    private String titleOf(JsonNode step) {
        return textOf(step, "title");
    }

    private String textOf(JsonNode step, String field) {
        JsonNode value = step == null ? null : step.get(field);
        return value == null || value.isNull() ? "" : value.asText();
    }

    /** 检查项统一转成文本后比较；对象形式的检查项用其 JSON 表示 */
    private Set<String> checkItemsOf(JsonNode step) {
        Set<String> items = new LinkedHashSet<>();
        JsonNode checks = step == null ? null : step.get("checkItems");
        if (checks != null && checks.isArray()) {
            checks.forEach(c -> items.add(c.isTextual() ? c.asText() : c.toString()));
        }
        return items;
    }

    public void saveVersionSnapshot(Sop sop, Long userId, String summary) {
        versionMapper.update(null,
            new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SopVersion>()
                .eq(SopVersion::getSopId, sop.getId())
                .eq(SopVersion::getIsCurrent, 1)
                .set(SopVersion::getIsCurrent, 0)
        );

        SopVersion v = new SopVersion();
        v.setSopId(sop.getId());
        v.setVersion(sop.getVersion());
        v.setContent(sop.getContent());
        v.setChangeSummary(summary);
        v.setIsCurrent(1);
        v.setCreatorId(userId);
        versionMapper.insert(v);
    }
}
