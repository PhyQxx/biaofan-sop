package com.biaofan.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.dto.Result;
import com.biaofan.dto.SopRequest;
import com.biaofan.entity.Sop;
import com.biaofan.mapper.SopMapper;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.SopService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * SOP模板控制器
 * <p>提供SOP模板的浏览、创建、更新、删除等管理功能。
 * 模板列表仅返回当前用户可见的已发布（published）SOP：个人 SOP 限本人，组织 SOP 限成员（含上级组织共享的）。</p>
 *
 * @RestController
 * @RequestMapping("/api/sop/templates")
 * @RequiredArgsConstructor
 */
@RestController
@RequestMapping("/api/sop/templates")
@RequiredArgsConstructor
public class SopTemplateController {

    private final SopService sopService;
    private final SopMapper sopMapper;
    private final SopAccessService sopAccessService;

    /**
     * 获取模板列表
     * <p>仅返回当前用户可见的已发布模板，支持按分类和标签过滤。</p>
     *
     * @param category 可选的分类过滤
     * @param tag      可选的标签过滤
     * @return 模板列表（仅已发布状态）
     */
    /** 模板列表（支持分类/标签过滤），只查当前用户可见的 published 状态 */
    @GetMapping
    public Result<Page<Sop>> list(
            @AuthenticationPrincipal Long userId,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String tag,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        if (pageSize > 100) pageSize = 100;
        if (page < 1) page = 1;
        LambdaQueryWrapper<Sop> q = new LambdaQueryWrapper<>();
        if (category != null && !category.isBlank()) q.eq(Sop::getCategory, category);
        q.eq(Sop::getStatus, "published");
        // 可见范围：个人空间限本人；组织 SOP 限成员；上级组织共享的 SOP 限下级组织成员
        SopAccessService.OrgScope scope = sopAccessService.getOrgScope(userId);
        List<Long> memberOrgIds = scope.getMemberOrgIds();
        List<Long> ancestorOrgIds = scope.getVisibleOrgIds().stream()
                .filter(id -> !memberOrgIds.contains(id)).toList();
        q.and(w -> {
            w.nested(n -> n.isNull(Sop::getOrgId).eq(Sop::getUserId, userId));
            if (!memberOrgIds.isEmpty()) {
                w.or(n -> n.in(Sop::getOrgId, memberOrgIds));
            }
            if (!ancestorOrgIds.isEmpty()) {
                w.or(n -> n.eq(Sop::getShareScope, "sub_shared").in(Sop::getOrgId, ancestorOrgIds));
            }
        });
        // Tag filtering in SQL using LIKE (tags stored as JSON array string)
        if (tag != null && !tag.isBlank()) {
            q.apply("JSON_CONTAINS(tags, {0})", "\"" + tag.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
        }
        q.orderByDesc(Sop::getUpdatedAt);
        Page<Sop> p = new Page<>(page, pageSize);
        Page<Sop> resultPage = sopMapper.selectPage(p, q);
        return Result.ok(resultPage);
    }

    /**
     * 创建模板
     *
     * @param userId 当前登录用户ID
     * @param req    模板创建请求体
     * @return 创建结果
     */
    /** 创建模板 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<Void> create(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody SopRequest req) {
        try {
            sopService.create(userId, null, req);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 更新模板
     *
     * @param id     模板ID
     * @param userId 当前登录用户ID（校验是否为模板所有者）
     * @param req    模板更新请求体
     * @return 更新结果
     */
    /** 更新模板 */
    @PutMapping("/{id}")
    public Result<Void> update(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody SopRequest req) {
        try {
            sopService.update(id, userId, req);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }

    /**
     * 删除模板
     *
     * @param id     模板ID
     * @param userId 当前登录用户ID（校验是否为模板所有者）
     * @return 删除结果
     */
    /** 删除模板 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId) {
        try {
            sopService.delete(id, userId);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 404);
        }
    }
}
