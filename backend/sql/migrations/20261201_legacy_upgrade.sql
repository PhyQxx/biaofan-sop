-- ============================================================================
-- 标帆 SOP：旧库一次性升级脚本
--
-- 适用场景：库结构早于 20261129_phase3.sql 的存量数据库（典型报错：
--   Unknown column 'assignee_ids' / 'share_scope' / 'period' 等）。
-- 内容：把 phase3 / phase4 / phase5 的全部变更 + 更早缺失的列一次补齐。
-- 幂等性：CREATE TABLE 带 IF NOT EXISTS 可重复执行；ALTER 为一次性，
--   重复执行会报 Duplicate column，属于正常现象。
-- 执行方式：
--   mysql -u<用户> -p biaofan < backend/sql/migrations/20261201_legacy_upgrade.sql
-- ============================================================================

-- ---------- 1. sop：共享范围 / 执行周期 / 软删除 ----------
ALTER TABLE sop
    ADD COLUMN share_scope VARCHAR(20) NOT NULL DEFAULT 'private' COMMENT '共享范围：private 仅本组织 / sub_shared 包含下级组织' AFTER status,
    ADD COLUMN period VARCHAR(20) NOT NULL DEFAULT 'none' COMMENT '执行周期：none/daily/weekly/monthly/yearly' AFTER category,
    ADD COLUMN deleted TINYINT NOT NULL DEFAULT 0 COMMENT '0 正常 1 已删除（回收站）' AFTER status,
    ADD INDEX idx_sop_period (period),
    ADD INDEX idx_sop_deleted (deleted);

-- 存量回填：原 category 兼作执行周期，迁移到 period
UPDATE sop SET period = category WHERE category IN ('daily', 'weekly', 'monthly', 'yearly');

-- ---------- 2. 周期实例与执行单建立关联 ----------
ALTER TABLE sop_execution
    ADD COLUMN instance_id BIGINT NULL COMMENT '关联的周期实例ID，由实例激活时写入' AFTER id,
    ADD INDEX idx_sop_execution_instance (instance_id);

-- ---------- 3. 派发跟踪 ----------
ALTER TABLE sop_dispatch
    ADD COLUMN assignee_id BIGINT NULL COMMENT '被指派人用户ID' AFTER assignee_ids,
    ADD COLUMN execution_id BIGINT NULL COMMENT '派发生成的执行单ID' AFTER assignee_id,
    ADD INDEX idx_sop_dispatch_execution (execution_id);

-- ---------- 4. 异常记录：步骤序号 / 现场照片 / AI 诊断 ----------
ALTER TABLE sop_exception
    ADD COLUMN step_index INT NULL COMMENT '异常发生的步骤序号' AFTER execution_id,
    ADD COLUMN image_urls TEXT NULL COMMENT '现场照片地址数组（JSON）' AFTER description,
    ADD COLUMN ai_diagnosis TEXT NULL COMMENT 'AI 诊断结果' AFTER image_urls;

-- ---------- 5. 定时任务指派人 ----------
ALTER TABLE schedule_task
    ADD COLUMN assignee_ids TEXT NULL COMMENT '被指派人用户ID数组（JSON），为空时只提醒创建人' AFTER user_id;

-- ---------- 6. 用户状态（启用 / 封禁） ----------
ALTER TABLE `user`
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'active' COMMENT 'active 正常 / banned 封禁' AFTER role,
    ADD INDEX idx_user_status (status);

-- ---------- 7. 组织：多级部门 / 停用 / Webhook ----------
ALTER TABLE organization
    ADD COLUMN parent_id BIGINT NULL COMMENT '父级组织ID，NULL 表示根组织' AFTER id,
    ADD COLUMN path VARCHAR(500) NULL COMMENT '组织路径，如 ,1,5,（便于递归查询）' AFTER parent_id,
    ADD COLUMN type VARCHAR(20) NULL COMMENT '组织类型：company / department' AFTER name,
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'active' COMMENT 'active 正常 / disabled 停用' AFTER type,
    ADD COLUMN webhook_url VARCHAR(500) NULL COMMENT '通知 Webhook 地址' AFTER logo_url,
    ADD COLUMN webhook_type VARCHAR(20) NULL COMMENT 'Webhook 类型：dingtalk / feishu' AFTER webhook_url,
    ADD INDEX idx_org_status (status);

-- 存量回填：旧组织没有层级信息，全部按根组织处理；类型默认公司
UPDATE organization SET path = CONCAT(',', id, ',') WHERE path IS NULL;
UPDATE organization SET type = 'company' WHERE type IS NULL;

-- ---------- 8. AI 向量模型可单独指定 ----------
ALTER TABLE ai_model_config
    ADD COLUMN embedding_model_name VARCHAR(100) NULL COMMENT '向量模型名称，为空时使用该类型的默认向量模型' AFTER model_name;

-- ---------- 9. 市场模板内容快照 ----------
ALTER TABLE marketplace_template
    ADD COLUMN content MEDIUMTEXT NULL COMMENT '审核通过时固化的 SOP 内容' AFTER step_count,
    ADD COLUMN sop_version INT NULL COMMENT '快照对应的 SOP 版本号' AFTER content;

-- ---------- 10. 积分流水归属组织（周期榜） ----------
ALTER TABLE gamification_score_history
    ADD COLUMN org_id BIGINT NULL COMMENT '积分所属组织，NULL 表示个人空间' AFTER user_id,
    ADD INDEX idx_score_history_org_time (org_id, created_at);

-- ---------- 11. 缺失的表 ----------
-- AI 调用用量日志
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

-- 加入组织审批申请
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

-- 组织知识库向量存储（DatabaseVectorStore 的 MySQL fallback 实现）
-- 注意 vector / metadata 用 MEDIUMTEXT：代码按字符串读写 JSON
CREATE TABLE IF NOT EXISTS sop_vector_store (
    id VARCHAR(64) PRIMARY KEY COMMENT '向量ID（SOP内容分片唯一标识）',
    sop_id BIGINT NOT NULL DEFAULT 0 COMMENT '所属 SOP',
    org_id BIGINT NOT NULL DEFAULT 0 COMMENT '所属组织',
    content MEDIUMTEXT NULL COMMENT '原文内容',
    vector MEDIUMTEXT NOT NULL COMMENT '向量（JSON 数组）',
    metadata MEDIUMTEXT NULL COMMENT '元数据（JSON）',
    INDEX idx_vector_org (org_id),
    INDEX idx_vector_sop (sop_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='组织知识库向量存储';
