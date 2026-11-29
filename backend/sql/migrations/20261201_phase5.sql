-- ============================================================================
-- 标帆 SOP：阶段 4 收尾（加入组织审批 + 业务分类与执行周期拆分）
-- 执行方式同前两份迁移。必须在部署对应版本后端之前执行。
-- ============================================================================

-- 加入组织审批：成员加入需要组织管理员审批
CREATE TABLE IF NOT EXISTS organization_join_request (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    org_id BIGINT NOT NULL COMMENT '组织ID',
    user_id BIGINT NOT NULL COMMENT '申请人',
    status VARCHAR(20) NOT NULL DEFAULT 'pending' COMMENT 'pending / approved / rejected',
    reason VARCHAR(200) NULL COMMENT '审批意见（驳回时可填）',
    reviewed_by BIGINT NULL COMMENT '审批人',
    reviewed_at DATETIME NULL COMMENT '审批时间',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_join_request (org_id, user_id),
    INDEX idx_join_request_org_status (org_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='加入组织审批申请';

-- 业务分类与执行周期拆分（4.3）
-- period 为执行周期（驱动周期实例生成），category 解放为业务分类
ALTER TABLE sop
    ADD COLUMN period VARCHAR(20) NOT NULL DEFAULT 'none' COMMENT '执行周期：none/daily/weekly/monthly/yearly' AFTER category,
    ADD INDEX idx_sop_period (period);

-- 存量数据回填：原 category 兼作执行周期，迁移到 period
UPDATE sop SET period = category WHERE category IN ('daily', 'weekly', 'monthly', 'yearly');

-- 组织停用（4.9）：停用后无法通过邀请码 / 加入申请进入
ALTER TABLE organization
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'active' COMMENT 'active 正常 / disabled 停用' AFTER type,
    ADD INDEX idx_org_status (status);
