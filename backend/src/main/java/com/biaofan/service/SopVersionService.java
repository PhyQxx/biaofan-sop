package com.biaofan.service;

import com.biaofan.entity.SopVersion;
import java.util.List;

/**
 * SOP版本服务接口
 * 提供SOP的历史版本查询和回滚功能
 */
public interface SopVersionService {
    /**
     * 获取SOP的所有历史版本
     * @param sopId SOP ID
     * @return 版本列表（按版本号降序）
     */
    List<SopVersion> getVersions(Long sopId);

    /**
     * 获取SOP指定版本号的版本详情
     * @param sopId SOP ID
     * @param version 版本号
     * @return 版本实体
     */
    SopVersion getVersion(Long sopId, Integer version);

    /**
     * 指定版本的内容快照；版本号为空或快照不存在时返回 null
     * @param sopId SOP ID
     * @param version 版本号
     * @return 版本内容 JSON，没有则为 null
     */
    String getContentAtVersion(Long sopId, Integer version);

    /**
     * 执行单 / 实例对应的 SOP 内容：优先使用开始执行时固化的版本快照，取不到时回退为 SOP 当前内容
     * @param sopId SOP ID
     * @param version 开始执行时固化的版本号（可为空）
     * @return 步骤内容 JSON
     */
    String resolveContent(Long sopId, Integer version);

    /**
     * 执行单 / 实例对应的 SOP：内容替换为固化版本，其余字段（标题等）取当前值
     * @param sopId SOP ID
     * @param version 开始执行时固化的版本号（可为空）
     * @return SOP，不存在时为 null
     */
    com.biaofan.entity.Sop getSopAtVersion(Long sopId, Integer version);

    /**
     * 回滚SOP到指定版本
     * @param sopId SOP ID
     * @param userId 操作者用户ID
     * @param targetVersion 目标版本号
     */
    void rollback(Long sopId, Long userId, Integer targetVersion);

    /**
     * 对比两个版本的差异
     * @param sopId SOP ID
     * @param v1 版本1 (通常是旧版本)
     * @param v2 版本2 (通常是新版本)
     * @return 差异结果
     */
    com.biaofan.dto.SopDiff getDiff(Long sopId, Integer v1, Integer v2);
}
