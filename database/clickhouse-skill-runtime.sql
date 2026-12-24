-- ClickHouse 22.3.2.1。先检查两表均有 sap_id，metric_scope、outcome 和 cache_result 支持新增值。
SELECT table, name, type FROM system.columns
WHERE database = 'LQ13_DataGovernance' AND table IN ('interface_monitor_event','interface_monitor_event_all')
AND name IN ('sap_id','metric_scope','outcome','cache_result','task_type','tokens');
-- 按现网集群发布流程在各节点执行。
ALTER TABLE LQ13_DataGovernance.interface_monitor_event
    ADD COLUMN IF NOT EXISTS task_type LowCardinality(String) DEFAULT '' COMMENT '名单 LIST、方案 PLAN 或模块 MODULE',
    ADD COLUMN IF NOT EXISTS tokens Nullable(UInt64) COMMENT 'START 输入或 FINISH 输出 Token';
ALTER TABLE LQ13_DataGovernance.interface_monitor_event_all
    ADD COLUMN IF NOT EXISTS task_type LowCardinality(String) DEFAULT '' COMMENT '名单 LIST、方案 PLAN 或模块 MODULE',
    ADD COLUMN IF NOT EXISTS tokens Nullable(UInt64) COMMENT 'START 输入或 FINISH 输出 Token';
