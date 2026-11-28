-- ============================================================================
-- 标帆 SOP：阶段 4（新功能）所需的表结构变更
-- 执行方式同 20261129_phase3.sql：mysql -u<用户> -p <数据库> < 本文件
-- 全部是新增列 / 新表，不改动既有数据。必须在部署对应版本后端之前执行。
-- ============================================================================

-- 4.8 SOP 软删除 / 回收站（MyBatis-Plus @TableLogic：查询自动过滤、删除改为置位）
ALTER TABLE sop
    ADD COLUMN deleted TINYINT NOT NULL DEFAULT 0 COMMENT '0 正常 1 已删除（回收站）' AFTER status,
    ADD INDEX idx_sop_deleted (deleted);

-- 4.9 用户状态（启用 / 封禁）
ALTER TABLE `user`
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'active' COMMENT 'active 正常 / banned 封禁' AFTER role,
    ADD INDEX idx_user_status (status);

-- 4.9 AI 调用用量记录
CREATE TABLE IF NOT EXISTS ai_call_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL COMMENT '调用用户',
    model_type VARCHAR(50) NULL COMMENT '模型类型',
    model_name VARCHAR(100) NULL COMMENT '模型名称',
    endpoint VARCHAR(100) NULL COMMENT '调用入口（chat 等）',
    duration_ms INT NULL COMMENT '耗时毫秒',
    success TINYINT NOT NULL DEFAULT 1 COMMENT '1 成功 0 失败',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_ai_call_user_time (user_id, created_at),
    INDEX idx_ai_call_time (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 调用用量日志';

-- 4.8 管理员审计日志表（实体已有但库表可能未建；幂等创建）
CREATE TABLE IF NOT EXISTS admin_audit_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    admin_id BIGINT NOT NULL COMMENT '操作管理员',
    action VARCHAR(100) NOT NULL COMMENT '操作（类.方法）',
    target_type VARCHAR(50) NULL COMMENT '目标类型（控制器名）',
    target_id BIGINT NULL COMMENT '目标 ID（路径变量，可空）',
    details VARCHAR(500) NULL COMMENT '请求参数摘要',
    ip VARCHAR(64) NULL COMMENT '来源 IP',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_audit_admin_time (admin_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员操作审计日志';
