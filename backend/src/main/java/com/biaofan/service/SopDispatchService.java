package com.biaofan.service;

import com.biaofan.dto.DispatchView;
import com.biaofan.entity.SopDispatch;
import java.time.LocalDateTime;
import java.util.List;

/**
 * SOP分发服务接口
 * 提供将SOP模板批量分发给多个用户的功能
 */
public interface SopDispatchService {
    /**
     * 批量分发SOP给多个用户
     * @param dispatcherId 分发者用户ID
     * @param templateIds 要分发的SOP模板ID列表
     * @param assigneeIds 被分发用户ID列表
     * @param deadline 截止时间（可为空，表示不限时）
     * @return 分发记录列表
     */
    List<SopDispatch> batchDispatch(Long dispatcherId, List<Long> templateIds, List<Long> assigneeIds,
                                    LocalDateTime deadline);

    /**
     * 获取当前用户发起的派发（含执行单的实时状态）
     * @param userId 用户ID（派发人）
     * @return 派发记录列表
     */
    List<DispatchView> getMyDispatches(Long userId);

    /**
     * 获取派发给当前用户的任务（含执行单的实时状态）
     * @param userId 用户ID（被指派人）
     * @return 派发记录列表
     */
    List<DispatchView> getReceivedDispatches(Long userId);
}
