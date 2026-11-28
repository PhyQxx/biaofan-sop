package com.biaofan.service;

import com.biaofan.entity.SopException;
import java.util.List;

/**
 * SOP异常服务接口
 * 提供SOP执行异常的上报、查询和处理功能
 */
public interface SopExceptionService {
    /**
     * 上报执行异常
     * @param reporterId 上报人用户ID
     * @param executionId 相关的执行记录ID
     * @param type 异常类型
     * @param description 异常描述
     * @return 创建的异常记录
     */
    SopException reportException(Long reporterId, Long executionId, String type, String description);

    /**
     * 上报执行异常（带步骤与现场照片）
     * @param reporterId 上报人用户ID（须为执行人）
     * @param executionId 相关的执行记录ID
     * @param type 异常类型
     * @param description 异常描述
     * @param stepIndex 异常发生的步骤序号（可为空）
     * @param imageUrls 现场照片地址（可为空）
     * @return 创建的异常记录
     */
    SopException reportException(Long reporterId, Long executionId, String type, String description,
                                 Integer stepIndex, List<String> imageUrls);

    /**
     * 获取异常记录列表（平台管理员用）
     * @param status 异常状态（如待处理、已处理，可为空查全部）
     * @return 异常记录列表
     */
    List<SopException> getExceptions(String status);

    /**
     * 获取当前用户可处理的异常（SOP 由其创建，或所在组织由其担任管理员）
     * @param userId 用户ID
     * @param status 异常状态（可为空查全部）
     * @return 异常视图列表（含 SOP 标题与人员昵称）
     */
    List<com.biaofan.dto.ExceptionView> getManageableExceptions(Long userId, String status);

    /**
     * 获取指定用户上报的异常记录
     * @param userId 用户ID
     * @param status 异常状态（可为空查全部）
     * @return 异常记录列表
     */
    List<SopException> getExceptionsByUser(Long userId, String status);

    /**
     * 获取异常记录，无权查看时抛出 403（上报人、执行人或可处理人可查看）
     * @param userId 当前用户ID
     * @param exceptionId 异常记录ID
     * @return 异常记录
     */
    SopException getAccessible(Long userId, Long exceptionId);

    /**
     * 标记异常已处理（仅 SOP 创建者、所在组织管理员或平台管理员可操作）
     * @param id 异常记录ID
     * @param resolvedBy 处理人用户ID
     * @param resolution 处理说明/解决方案
     */
    void resolve(Long id, Long resolvedBy, String resolution);
}
