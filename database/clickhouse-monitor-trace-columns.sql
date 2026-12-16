-- ClickHouse 22.3.2.1。链路查询上线前在对应本地表和分布式表上执行。
ALTER TABLE LQ13_DataGovernance.interface_monitor_event
    ADD COLUMN IF NOT EXISTS started_at Nullable(DateTime64(3, 'Asia/Shanghai')) COMMENT '工作流或服务节点的实际开始时间',
    ADD COLUMN IF NOT EXISTS node_id Nullable(String) COMMENT '工作流定义 ID 或稳定的服务操作标识',
    ADD COLUMN IF NOT EXISTS node_name Nullable(String) COMMENT '执行时的工作流名称或服务操作名称',
    ADD COLUMN IF NOT EXISTS parent_attempt_id Nullable(String) COMMENT '直接父节点的执行标识，入口或旧记录为空';

ALTER TABLE LQ13_DataGovernance.interface_monitor_event_all
    ADD COLUMN IF NOT EXISTS started_at Nullable(DateTime64(3, 'Asia/Shanghai')) COMMENT '工作流或服务节点的实际开始时间',
    ADD COLUMN IF NOT EXISTS node_id Nullable(String) COMMENT '工作流定义 ID 或稳定的服务操作标识',
    ADD COLUMN IF NOT EXISTS node_name Nullable(String) COMMENT '执行时的工作流名称或服务操作名称',
    ADD COLUMN IF NOT EXISTS parent_attempt_id Nullable(String) COMMENT '直接父节点的执行标识，入口或旧记录为空';

ALTER TABLE LQ13_DataGovernance.interface_monitor_batch_event
    ADD COLUMN IF NOT EXISTS attempt_id Nullable(String) COMMENT '单次批量 HTTP 调用标识，旧记录为空',
    ADD COLUMN IF NOT EXISTS parent_attempt_id Nullable(String) COMMENT '发起本次批量 HTTP 调用的节点执行标识';

ALTER TABLE LQ13_DataGovernance.interface_monitor_batch_event_all
    ADD COLUMN IF NOT EXISTS attempt_id Nullable(String) COMMENT '单次批量 HTTP 调用标识，旧记录为空',
    ADD COLUMN IF NOT EXISTS parent_attempt_id Nullable(String) COMMENT '发起本次批量 HTTP 调用的节点执行标识';
