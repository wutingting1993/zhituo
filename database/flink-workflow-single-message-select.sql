-- 单条工作流完成消息，源表 workflow_kafka 仅包含工作流记录。
-- 源列 eventId batchId traceId attemptId parentAttemptId nodeId nodeName startedAt finishedAt elapsedMillis outcome source input output
-- elapsedMillis 为 BIGINT，其余为 STRING。时间为北京时间 yyyy-MM-dd HH:mm:ss.SSS。
-- 假设版本为 1，input/output 为脱敏文本，NULL 表示未采集。两个 SELECT 组分别绑定 Sink。

-- LQ13_DataGovernance.interface_monitor_event
SELECT
    CONCAT(eventId, '-', 'START') AS `event_id`,
    CAST(1 AS INT) AS `schema_version`,
    CAST(startedAt AS TIMESTAMP(3)) AS `occurred_at`,
    CAST(SUBSTRING(startedAt, 1, 10) AS DATE) AS `occurred_date`,
    batchId AS `batch_id`,
    traceId AS `trace_id`,
    '' AS `execution_id`,
    attemptId AS `attempt_id`,
    '' AS `interface_id`,
    '' AS `agent_id`,
    CAST(NULL AS STRING) AS `agent_version`,
    CAST(NULL AS STRING) AS `bbk_id`,
    COALESCE(`source`, '') AS `source`,
    'WORKFLOW' AS `metric_scope`,
    'START' AS `event_phase`,
    CAST(startedAt AS TIMESTAMP(3)) AS `started_at`,
    '' AS `outcome`,
    '' AS `failure_kind`,
    CAST(NULL AS BIGINT) AS `elapsed_millis`,
    '' AS `cache_result`,
    CAST(NULL AS INT) AS `http_status`,
    CAST(NULL AS STRING) AS `error_code`,
    CAST(NULL AS STRING) AS `error_message`,
    nodeId AS `node_id`,
    nodeName AS `node_name`,
    parentAttemptId AS `parent_attempt_id`
FROM workflow_kafka

UNION ALL

SELECT
    CONCAT(eventId, '-', 'FINISH') AS `event_id`,
    CAST(1 AS INT) AS `schema_version`,
    CAST(finishedAt AS TIMESTAMP(3)) AS `occurred_at`,
    CAST(SUBSTRING(finishedAt, 1, 10) AS DATE) AS `occurred_date`,
    batchId AS `batch_id`,
    traceId AS `trace_id`,
    '' AS `execution_id`,
    attemptId AS `attempt_id`,
    '' AS `interface_id`,
    '' AS `agent_id`,
    CAST(NULL AS STRING) AS `agent_version`,
    CAST(NULL AS STRING) AS `bbk_id`,
    COALESCE(`source`, '') AS `source`,
    'WORKFLOW' AS `metric_scope`,
    'FINISH' AS `event_phase`,
    CAST(startedAt AS TIMESTAMP(3)) AS `started_at`,
    outcome AS `outcome`,
    '' AS `failure_kind`,
    elapsedMillis AS `elapsed_millis`,
    '' AS `cache_result`,
    CAST(NULL AS INT) AS `http_status`,
    CAST(NULL AS STRING) AS `error_code`,
    CAST(NULL AS STRING) AS `error_message`,
    nodeId AS `node_id`,
    nodeName AS `node_name`,
    parentAttemptId AS `parent_attempt_id`
FROM workflow_kafka;

-- LQ13_DataGovernance.interface_monitor_payload
SELECT
    CAST(SUBSTRING(startedAt, 1, 10) AS DATE) AS `batch_date`,
    batchId AS `batch_id`,
    traceId AS `trace_id`,
    'WORKFLOW' AS `node_kind`,
    nodeId AS `node_id`,
    attemptId AS `attempt_id`,
    CAST(NULL AS STRING) AS `execution_id`,
    'REQUEST' AS `direction`,
    CAST(startedAt AS TIMESTAMP(3)) AS `occurred_at`,
    `input` AS `body`,
    CASE WHEN `input` IS NULL THEN 'NOT_CAPTURED' WHEN `input` = '' THEN 'EMPTY' ELSE 'CAPTURED' END AS `body_status`,
    CAST(NULL AS STRING) AS `content_type`,
    CAST(OCTET_LENGTH(`input`) AS BIGINT) AS `byte_count`,
    CAST(NULL AS STRING) AS `request_url`,
    CAST(NULL AS STRING) AS `request_headers`,
    CAST(NULL AS STRING) AS `response_headers`
FROM workflow_kafka

UNION ALL

SELECT
    CAST(SUBSTRING(startedAt, 1, 10) AS DATE) AS `batch_date`,
    batchId AS `batch_id`,
    traceId AS `trace_id`,
    'WORKFLOW' AS `node_kind`,
    nodeId AS `node_id`,
    attemptId AS `attempt_id`,
    CAST(NULL AS STRING) AS `execution_id`,
    'RESPONSE' AS `direction`,
    CAST(finishedAt AS TIMESTAMP(3)) AS `occurred_at`,
    `output` AS `body`,
    CASE WHEN `output` IS NULL THEN 'NOT_CAPTURED' WHEN `output` = '' THEN 'EMPTY' ELSE 'CAPTURED' END AS `body_status`,
    CAST(NULL AS STRING) AS `content_type`,
    CAST(OCTET_LENGTH(`output`) AS BIGINT) AS `byte_count`,
    CAST(NULL AS STRING) AS `request_url`,
    CAST(NULL AS STRING) AS `request_headers`,
    CAST(NULL AS STRING) AS `response_headers`
FROM workflow_kafka;
