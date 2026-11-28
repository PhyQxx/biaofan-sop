package com.biaofan.controller;

import com.biaofan.dto.Result;
import com.biaofan.dto.SopDiff;
import com.biaofan.entity.SopVersion;
import com.biaofan.service.SopAccessService;
import com.biaofan.service.SopVersionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * SOP版本控制器
 * <p>提供SOP版本历史查询、查看指定版本、回滚到指定版本等功能。
 * 每次SOP发布（publish）时会生成新的版本记录。</p>
 * 版本历史对 SOP 可见者开放；回滚需要编辑权限（创建者或组织管理员）。
 *
 * @RestController
 * @RequestMapping("/api/sop")
 * @RequiredArgsConstructor
 */
@RestController
@RequestMapping("/api/sop")
@RequiredArgsConstructor
public class SopVersionController {

    private final SopVersionService versionService;
    private final SopAccessService sopAccessService;

    /**
     * 获取SOP的版本历史列表
     * <p>返回指定SOP所有历史版本的列表，按版本号降序排列。</p>
     *
     * @param id     SOP ID
     * @param userId 当前登录用户ID（校验是否可查看该 SOP）
     * @return 版本列表
     */
    @GetMapping("/{id}/versions")
    public Result<List<SopVersion>> versions(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId) {
        sopAccessService.getVisibleSop(id, userId);
        return Result.ok(versionService.getVersions(id));
    }

    /**
     * 获取SOP指定版本的详情
     *
     * @param id      SOP ID
     * @param version 版本号
     * @param userId  当前登录用户ID（校验是否可查看该 SOP）
     * @return 版本详情
     */
    @GetMapping("/{id}/versions/{version}")
    public Result<SopVersion> version(
            @PathVariable Long id,
            @PathVariable Integer version,
            @AuthenticationPrincipal Long userId) {
        try {
            sopAccessService.getVisibleSop(id, userId);
            return Result.ok(versionService.getVersion(id, version));
        } catch (RuntimeException e) {
            return Result.fail(e, 404);
        }
    }

    /**
     * 对比两个版本的差异
     */
    @GetMapping("/{id}/diff")
    public Result<SopDiff> diff(
            @PathVariable Long id,
            @RequestParam Integer v1,
            @RequestParam Integer v2,
            @AuthenticationPrincipal Long userId) {
        sopAccessService.getVisibleSop(id, userId);
        return Result.ok(versionService.getDiff(id, v1, v2));
    }

    /**
     * 回滚SOP到指定版本
     * <p>将SOP内容恢复为指定历史版本的内容，同时生成新的版本记录。</p>
     *
     * @param id      SOP ID
     * @param version 目标版本号
     * @param userId  当前登录用户ID（需有编辑权限）
     * @return 操作结果
     */
    @PostMapping("/{id}/rollback/{version}")
    public Result<Void> rollback(
            @PathVariable Long id,
            @PathVariable Integer version,
            @AuthenticationPrincipal Long userId) {
        try {
            versionService.rollback(id, userId, version);
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.fail(e, 400);
        }
    }
}
