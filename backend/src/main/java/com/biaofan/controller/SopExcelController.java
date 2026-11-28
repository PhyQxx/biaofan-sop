package com.biaofan.controller;

import com.alibaba.excel.EasyExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.dto.Result;
import com.biaofan.dto.SopExcelRow;
import com.biaofan.dto.SopRequest;
import com.biaofan.entity.Sop;
import com.biaofan.mapper.SopMapper;
import com.biaofan.service.OrganizationService;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.SopService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * SOP Excel 导入 / 导出（4.7）
 * - 导出：一个步骤一行（步骤标题 / 说明 / 时长 / 检查项）
 * - 导入：同样格式，每次导入生成一个 SOP 草稿，标题由请求参数指定
 */
@RestController
@RequestMapping("/api/sop")
@RequiredArgsConstructor
public class SopExcelController {

    private final SopService sopService;
    private final SopMapper sopMapper;
    private final SopAccessService sopAccessService;
    private final OrganizationService organizationService;

    /** 检查项之间的分隔符 */
    static final String CHECK_SEPARATOR = ";";

    /**
     * 导出 SOP 为 Excel（可查看者可用）
     */
    @GetMapping("/{id}/export")
    public void export(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId,
            HttpServletResponse response) throws IOException {
        Sop sop = sopAccessService.getVisibleSop(id, userId);
        List<SopExcelRow> rows = new ArrayList<>();
        List<Map<String, Object>> steps = parseSteps(sop.getContent());
        for (int i = 0; i < steps.size(); i++) {
            Map<String, Object> step = steps.get(i);
            rows.add(SopExcelRow.builder()
                    .order(i + 1)
                    .title(str(step.get("title")))
                    .description(str(step.get("description")))
                    .duration(step.get("duration") == null ? "" : String.valueOf(step.get("duration")))
                    .checkItems(joinChecks(step.get("checkItems")))
                    .build());
        }

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        String filename = URLEncoder.encode(
                (sop.getTitle() == null ? "SOP" : sop.getTitle()) + "_" + java.time.LocalDate.now(),
                StandardCharsets.UTF_8);
        response.setHeader("Content-Disposition", "attachment;filename*=utf-8''" + filename + ".xlsx");
        EasyExcel.write(response.getOutputStream(), SopExcelRow.class)
                .sheet("SOP步骤")
                .doWrite(rows);
    }

    /**
     * 从 Excel 导入为 SOP 草稿
     * 模板列：序号 | 步骤标题 | 步骤说明 | 预计时长(分钟) | 检查项(分号分隔)
     *
     * @param title 导入生成的 SOP 标题（必填）
     * @param orgId 组织 ID（可选；传入时须为该组织成员）
     */
    @PostMapping("/import")
    public Result<Sop> importExcel(
            @AuthenticationPrincipal Long userId,
            @RequestParam(required = false) Long orgId,
            @RequestParam String title,
            @RequestParam("file") MultipartFile file) throws IOException {
        if (title == null || title.isBlank()) {
            return Result.fail(400, "请填写导入后的 SOP 标题");
        }
        if (orgId != null && !organizationService.isMember(userId, orgId)) {
            return Result.fail(403, "您不是该组织的成员");
        }
        if (file == null || file.isEmpty()) {
            return Result.fail(400, "请选择要导入的 Excel 文件");
        }

        List<SopExcelRow> rows;
        try {
            rows = EasyExcel.read(file.getInputStream())
                    .head(SopExcelRow.class)
                    .sheet()
                    .doReadSync();
        } catch (Exception e) {
            return Result.fail(400, "Excel 解析失败，请使用导出的模板格式");
        }
        if (rows == null || rows.isEmpty()) {
            return Result.fail(400, "Excel 中没有步骤数据");
        }

        List<SopRequest.StepItem> steps = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            SopExcelRow row = rows.get(i);
            if (row.getTitle() == null || row.getTitle().isBlank()) {
                return Result.fail(400, "第 " + (i + 2) + " 行缺少步骤标题");
            }
            SopRequest.StepItem step = new SopRequest.StepItem();
            step.setTitle(row.getTitle().trim());
            step.setDescription(row.getDescription());
            try {
                step.setDuration(row.getDuration() == null || row.getDuration().isBlank()
                        ? 10 : Math.max(0, Integer.parseInt(row.getDuration().trim())));
            } catch (NumberFormatException e) {
                return Result.fail(400, "第 " + (i + 2) + " 行时长不是数字");
            }
            List<String> checks = new ArrayList<>();
            if (row.getCheckItems() != null && !row.getCheckItems().isBlank()) {
                for (String c : row.getCheckItems().split(CHECK_SEPARATOR)) {
                    if (!c.isBlank()) checks.add(c.trim());
                }
            }
            step.setCheckItems(checks);
            steps.add(step);
        }

        SopRequest req = new SopRequest();
        req.setTitle(title.trim());
        req.setCategory("daily");
        req.setContent(steps);
        return Result.ok(sopService.create(userId, orgId, req));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> parseSteps(String content) {
        List<Map<String, Object>> steps = new ArrayList<>();
        if (content == null || content.isBlank() || "null".equals(content)) {
            return steps;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode root =
                    new com.fasterxml.jackson.databind.ObjectMapper().readTree(content);
            if (root != null && root.isArray()) {
                for (com.fasterxml.jackson.databind.JsonNode node : root) {
                    steps.add((Map<String, Object>) new com.fasterxml.jackson.databind.ObjectMapper()
                            .convertValue(node, Map.class));
                }
            }
        } catch (Exception ignored) {
        }
        return steps;
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String joinChecks(Object checks) {
        if (!(checks instanceof List<?> list) || list.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Object item : list) {
            String text = item instanceof String s ? s : String.valueOf(item);
            if (!text.isBlank()) {
                if (sb.length() > 0) sb.append(CHECK_SEPARATOR);
                sb.append(text);
            }
        }
        return sb.toString();
    }
}
