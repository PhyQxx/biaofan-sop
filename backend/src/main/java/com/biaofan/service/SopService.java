package com.biaofan.service;

import java.util.List;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.biaofan.entity.Sop;
import com.biaofan.dto.SopRequest;

/**
 * SOP（标准操作程序）服务接口
 * 提供SOP的创建、编辑、发布、删除等生命周期管理功能
 */
public interface SopService {
    /**
     * 获取当前用户的SOP列表（分页）
     * @param userId 用户ID
     * @param orgId 组织ID
     * @param page 页码
     * @param size 每页数量
     * @return SOP分页列表
     */
    IPage<Sop> getMySops(Long userId, Long orgId, int page, int size, String keyword, String category, String status);

    /**
     * 根据ID获取SOP详情
     * @param id SOP ID
     * @param userId 当前用户ID（用于权限校验）
     * @return SOP实体
     */
    Sop getById(Long id, Long userId);

    /**
     * 创建新的SOP
     * @param userId 创建者用户ID
     * @param orgId 组织ID
     * @param req SOP创建请求（包含标题、步骤等内容）
     * @return 创建的SOP实体
     */
    Sop create(Long userId, Long orgId, SopRequest req);

    /**
     * 更新SOP内容
     * @param id SOP ID
     * @param userId 当前用户ID
     * @param req SOP更新请求
     */
    void update(Long id, Long userId, SopRequest req);

    /**
     * 删除SOP（仅创建者可删除）
     * @param id SOP ID
     * @param userId 当前用户ID
     */
    void delete(Long id, Long userId);

    /**
     * 发布SOP
     * @param id SOP ID
     * @param userId 发布者用户ID
     */
    void publish(Long id, Long userId);

    /**
     * 发布SOP（带变更摘要）
     * @param id SOP ID
     * @param userId 发布者用户ID
     * @param changeSummary 本次发布的变更说明
     */
    void publish(Long id, Long userId, String changeSummary);

    /**
     * 提交 SOP 进行审核（针对组织空间）
     * @param id SOP ID
     * @param userId 提交者用户ID
     */
    void submitForReview(Long id, Long userId);

    /**
     * 审核通过 SOP
     * @param id SOP ID
     * @param reviewerId 审核者用户ID
     * @param comment 审核意见
     */
    void approve(Long id, Long reviewerId, String comment);

    /**
     * 审核驳回 SOP
     * @param id SOP ID
     * @param reviewerId 审核者用户ID
     * @param comment 审核意见
     */
    void reject(Long id, Long reviewerId, String comment);

    /**
     * 回收站：本人创建的、或本人管理的组织内被删除的 SOP（4.8）
     */
    List<Sop> getRecycleBin(Long userId);

    /**
     * 回收站恢复（仅 SOP 创建者）
     */
    void restoreFromRecycleBin(Long userId, Long sopId);

    /**
     * 回收站彻底删除（仅 SOP 创建者；删除关联的版本 / 任务 / 草稿等记录）
     */
    void purgeFromRecycleBin(Long userId, Long sopId);

    /**
     * 将个人 SOP 转移到组织
     * @param id SOP ID
     * @param userId 操作者ID
     * @param orgId 目标组织ID
     */
    void transferToOrganization(Long id, Long userId, Long orgId);
}
