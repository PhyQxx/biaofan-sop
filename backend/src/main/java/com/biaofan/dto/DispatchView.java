package com.biaofan.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 派发记录视图
 * 把派发记录、对应的执行单状态、SOP 标题和人员昵称拼在一起返回给前端
 */
@Data
@Builder
public class DispatchView {
    /** 派发记录ID */
    private Long id;
    /** 被派发的 SOP ID */
    private Long sopId;
    private String sopTitle;
    /** 被指派人 */
    private Long assigneeId;
    private String assigneeName;
    /** 派发生成的执行单ID */
    private Long executionId;
    /** 执行单状态：pending / in_progress / completed / overdue / abnormal / cancelled */
    private String executionStatus;
    /** 截止时间 */
    private LocalDateTime deadline;
    private LocalDateTime dispatchedAt;
    /** 派发人 */
    private Long dispatcherId;
    private String dispatcherName;
}
