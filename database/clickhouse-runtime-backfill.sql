-- 历史迁移。先替换左右边界，按发生日分段，在一个协调节点执行一次。先核对生产列和物化列。
-- 本机 occurred_date 是 MATERIALIZED，若生产是普通列则显式追加 occurred_date 并写入 toDate(occurred_at)。
-- 旧表 rand() 分片，同一事件可散落在多个分片。目标按批次路由，重发键稳定后本地 FINAL 去重。

INSERT INTO LQ13_DataGovernance.interface_monitor_event_all_v2
(
    event_id, occurred_at, interface_id, agent_id, metric_scope, event_phase, outcome, failure_kind,
    cache_result, elapsed_millis, batch_id, trace_id, execution_id, attempt_id, agent_version,
    http_status, error_code, error_message, schema_version, bbk_id, source, started_at, node_id,
    node_name, parent_attempt_id, sap_id, task_type, tokens,
    ingested_at
)
SELECT
    event_id, occurred_at, interface_id, agent_id, metric_scope, event_phase, outcome, failure_kind,
    cache_result, elapsed_millis, batch_id, trace_id, execution_id, attempt_id, agent_version,
    http_status, error_code, error_message, schema_version, bbk_id, source, started_at, node_id,
    node_name, parent_attempt_id, sap_id, task_type, tokens,
    occurred_at AS ingested_at
FROM LQ13_DataGovernance.interface_monitor_event_all FINAL
WHERE occurred_at >= toDateTime64('__FROM__',3,'Asia/Shanghai')
    AND occurred_at < toDateTime64('__UNTIL__',3,'Asia/Shanghai')
SETTINGS insert_distributed_sync=1,max_threads=3,max_memory_usage=2147483648;

INSERT INTO LQ13_DataGovernance.interface_monitor_batch_event_all_v2
(
    event_id, schema_version, batch_id, occurred_at, entrypoint, agent_id, event_phase, outcome,
    elapsed_millis, query_count, trace_id, agent_version, latency_scope, business_outcome,
    http_status, write_outcome, error_code, error_message, interface_id, rule_id, query_index,
    attempt_id, parent_attempt_id, bbk_id, sap_id,
    ingested_at
)
SELECT
    event_id, schema_version, batch_id, occurred_at, entrypoint, agent_id, event_phase, outcome,
    elapsed_millis, query_count, trace_id, agent_version, latency_scope, business_outcome,
    http_status, write_outcome, error_code, error_message, interface_id, rule_id, query_index,
    attempt_id, parent_attempt_id, bbk_id, sap_id,
    occurred_at AS ingested_at
FROM LQ13_DataGovernance.interface_monitor_batch_event_all FINAL
WHERE occurred_at >= toDateTime64('__FROM__',3,'Asia/Shanghai')
    AND occurred_at < toDateTime64('__UNTIL__',3,'Asia/Shanghai')
SETTINGS insert_distributed_sync=1,max_threads=3,max_memory_usage=2147483648;

-- 同一时间段核对唯一事件键数。旧表可能跨分片重复，不能直接使用 count()。
WITH toDateTime64('__FROM__',3,'Asia/Shanghai') AS lo, toDateTime64('__UNTIL__',3,'Asia/Shanghai') AS hi
SELECT 'event' AS source_table,uniqExact(tuple(toDate(occurred_at),batch_id,ifNull(attempt_id,''),event_id)) AS event_keys
FROM LQ13_DataGovernance.interface_monitor_event_all
WHERE occurred_at >= lo AND occurred_at < hi
UNION ALL
SELECT 'event_v2' AS source_table,uniqExact(tuple(toDate(occurred_at),batch_id,ifNull(attempt_id,''),event_id)) AS event_keys
FROM LQ13_DataGovernance.interface_monitor_event_all_v2
WHERE occurred_at >= lo AND occurred_at < hi
UNION ALL
SELECT 'batch_event' AS source_table,uniqExact(tuple(toDate(occurred_at),batch_id,ifNull(attempt_id,''),event_id)) AS event_keys
FROM LQ13_DataGovernance.interface_monitor_batch_event_all
WHERE occurred_at >= lo AND occurred_at < hi
UNION ALL
SELECT 'batch_event_v2' AS source_table,uniqExact(tuple(toDate(occurred_at),batch_id,ifNull(attempt_id,''),event_id)) AS event_keys
FROM LQ13_DataGovernance.interface_monitor_batch_event_all_v2
WHERE occurred_at >= lo AND occurred_at < hi
SETTINGS max_threads=3,max_memory_usage=2147483648;

INSERT INTO LQ13_DataGovernance.interface_monitor_payload_all_v2
    (batch_date, batch_id, trace_id, node_kind, node_id, attempt_id, execution_id, direction,
    occurred_at, body, body_status, content_type, byte_count, request_url, request_headers, response_headers)
SELECT batch_date, batch_id, trace_id, node_kind, node_id, attempt_id, execution_id, direction,
    occurred_at, body, body_status, content_type, byte_count, request_url, request_headers, response_headers
FROM LQ13_DataGovernance.interface_monitor_payload_all FINAL
WHERE occurred_at >= toDateTime64('__FROM__',3,'Asia/Shanghai')
    AND occurred_at < toDateTime64('__UNTIL__',3,'Asia/Shanghai')
SETTINGS insert_distributed_sync=1;
