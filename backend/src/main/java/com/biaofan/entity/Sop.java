package com.biaofan.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * SOP标准操作流程实体类
 * 存储SOP模板的元数据信息，包括标题、描述、内容、分类、标签等
 */
@Data
@TableName("sop")
public class Sop {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long orgId;

    /** 共享范围: private (仅本组织), sub_shared (包含子部门) */
    private String shareScope;

    private String title;

    private String description;
    private String content; // JSON string
    private String category;
    /** 执行周期：none / daily / weekly / monthly / yearly（驱动周期实例生成） */
    private String period;
    private String tags; // JSON array string
    @TableField("version")
    private Integer version;
    private String status; // draft / published
    /** 软删除标记（@TableLogic：查询自动过滤、deleteById 改为置位） */
    @TableLogic
    private Integer deleted;
    private Long userId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime publishedAt;
}
