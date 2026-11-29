package com.biaofan.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * SOP执行记录实体类
 * 记录用户执行SOP的实例，包括执行状态、当前步骤、开始/完成时间等
 */
@Data
@TableName("sop_execution")
public class SopExecution {
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 关联的周期实例ID，由实例激活时生成；单次执行 / 派发的执行单为空 */
    private Long instanceId;

    private Long orgId;

    private Long sopId;
    private Integer sopVersion;
    private Long executorId;
    private String status; // pending / in_progress / completed / abnormal
    private Integer currentStep;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private LocalDateTime deadline;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // ==== 以下为列表接口填充的展示字段（非持久化，4.1 消除前端 N+1） ====
    @TableField(exist = false)
    private String sopTitle;
    @TableField(exist = false)
    private String sopCategory;
    @TableField(exist = false)
    private Integer stepCount;
}
