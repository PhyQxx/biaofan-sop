package com.biaofan.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 加入组织审批申请（4.2）
 * <p>成员加入组织需要组织管理员审批；同一用户对同一组织只有一条记录（重复申请被拒绝）。
 */
@Data
@TableName("organization_join_request")
public class OrganizationJoinRequest {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orgId;
    private Long userId;
    /** pending / approved / rejected */
    private String status;
    /** 审批意见（驳回时可填） */
    private String reason;
    private Long reviewedBy;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;
}
