package com.biaofan.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 异常记录视图
 * 把异常记录、所属 SOP 标题、上报人昵称拼在一起返回给前端（异常看板使用）
 */
@Data
@Builder
public class ExceptionView {
    private Long id;
    /** 异常发生的步骤序号 */
    private Integer stepIndex;
    private Long executionId;
    private Long sopId;
    private String sopTitle;
    private String type;
    private String description;
    /** 现场照片地址数组（JSON 字符串，可为空） */
    private String imageUrls;
    /** 状态：pending / resolved */
    private String status;
    private String resolution;
    private LocalDateTime reportedAt;
    private LocalDateTime resolvedAt;
    private Long reporterId;
    private String reporterName;
    private Long resolvedBy;
    private String resolvedByName;
}
