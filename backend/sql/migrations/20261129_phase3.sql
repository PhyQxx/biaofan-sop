-- ============================================================================
-- 标帆 SOP：阶段 3（逻辑缺陷修复）所需的表结构变更
--
-- 执行方式（项目没有引入 Flyway，需要手动执行）：
--   mysql -u<用户> -p <数据库> < backend/sql/migrations/20261129_phase3.sql
--
-- 全部是"新增可空列 + 索引"，不修改、不删除既有数据。
-- 必须在部署对应版本的后端之前执行，否则涉及这些表的查询会报"Unknown column"。
-- ============================================================================

-- 3.2 周期实例与执行单建立关联（激活实例时生成的执行单写回 instance_id）
ALTER TABLE sop_execution
    ADD COLUMN instance_id BIGINT NULL COMMENT '关联的周期实例ID，由实例激活时写入' AFTER id,
    ADD INDEX idx_sop_execution_instance (instance_id);

-- 3.6 派发跟踪：记录这条派发对应哪个被指派人、哪条执行单
ALTER TABLE sop_dispatch
    ADD COLUMN assignee_id BIGINT NULL COMMENT '被指派人用户ID' AFTER assignee_ids,
    ADD COLUMN execution_id BIGINT NULL COMMENT '派发生成的执行单ID' AFTER assignee_id,
    ADD INDEX idx_sop_dispatch_execution (execution_id);

-- 3.7 周期榜：积分流水记录归属的组织，才能按组织、按周 / 月统计
ALTER TABLE gamification_score_history
    ADD COLUMN org_id BIGINT NULL COMMENT '积分所属组织，NULL 表示个人空间' AFTER user_id,
    ADD INDEX idx_score_history_org_time (org_id, created_at);

-- 3.9 模板内容快照：审核通过时固化内容，之后原 SOP 再被修改也不影响已上架的模板
ALTER TABLE marketplace_template
    ADD COLUMN content MEDIUMTEXT NULL COMMENT '审核通过时固化的 SOP 内容' AFTER step_count,
    ADD COLUMN sop_version INT NULL COMMENT '快照对应的 SOP 版本号' AFTER content;

-- 3.10 向量模型可以单独指定（如 deepseek 没有向量接口，需要指定其它向量模型）
ALTER TABLE ai_model_config
    ADD COLUMN embedding_model_name VARCHAR(100) NULL COMMENT '向量模型名称，为空时使用该类型的默认向量模型' AFTER model_name;

-- 3.11 定时任务可以指派给其他人
ALTER TABLE schedule_task
    ADD COLUMN assignee_ids TEXT NULL COMMENT '被指派人用户ID数组（JSON），为空时只提醒创建人' AFTER user_id;

-- 3.13 异常记录保存发生的步骤与现场照片
ALTER TABLE sop_exception
    ADD COLUMN step_index INT NULL COMMENT '异常发生的步骤序号' AFTER execution_id,
    ADD COLUMN image_urls TEXT NULL COMMENT '现场照片地址数组（JSON）' AFTER description;
