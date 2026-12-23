-- 将 monitor_kafka 替换为已解析平铺 JSON 的 Flink 源表名。两段 SELECT 分别绑定对应 Sink。
-- 源字段 schemaVersion、httpStatus 为 INT，elapsedMillis、byteCount 为 BIGINT，其余为 STRING。
-- 时间为北京时间 yyyy-MM-dd HH:mm:ss.SSS，batchDate 为 yyyy-MM-dd。可选字段缺失时读为 NULL。

-- 1. LQ13_DataGovernance.interface_monitor_event
SELECT
    eventId AS event_id,
    schemaVersion AS schema_version,
    CAST(occurredAt AS TIMESTAMP(3)) AS occurred_at,
    CAST(SUBSTRING(occurredAt, 1, 10) AS DATE) AS occurred_date,
    batchId AS batch_id,
    traceId AS trace_id,
    '' AS execution_id,
    attemptId AS attempt_id,
    '' AS interface_id,
    COALESCE(agentId, '') AS agent_id,
    agentVersion AS agent_version,
    bbkId AS bbk_id,
    COALESCE(NULLIF(`source`, ''), 'OTHER') AS `source`,
    'WORKFLOW' AS metric_scope,
    CASE WHEN eventType = 'WORKFLOW_STARTED' THEN 'START' ELSE 'FINISH' END AS event_phase,
    CAST(startedAt AS TIMESTAMP(3)) AS started_at,
    CASE WHEN eventType = 'WORKFLOW_STARTED' THEN '' ELSE outcome END AS outcome,
    CASE WHEN eventType = 'WORKFLOW_FINISHED' AND outcome = 'FAILURE'
         THEN COALESCE(failureKind, '') ELSE '' END AS failure_kind,
    CASE WHEN eventType = 'WORKFLOW_FINISHED' THEN elapsedMillis END AS elapsed_millis,
    '' AS cache_result,
    httpStatus AS http_status,
    errorCode AS error_code,
    errorMessage AS error_message,
    nodeId AS node_id,
    nodeName AS node_name,
    parentAttemptId AS parent_attempt_id
FROM monitor_kafka
WHERE eventType IN ('WORKFLOW_STARTED', 'WORKFLOW_FINISHED');

-- 2. LQ13_DataGovernance.interface_monitor_payload
-- 跨日响应仍沿用节点开始日 batchDate。
SELECT
    CAST(batchDate AS DATE) AS batch_date,
    batchId AS batch_id,
    traceId AS trace_id,
    'WORKFLOW' AS node_kind,
    nodeId AS node_id,
    attemptId AS attempt_id,
    CAST(NULL AS STRING) AS execution_id,
    CASE WHEN eventType = 'WORKFLOW_STARTED' THEN 'REQUEST' ELSE 'RESPONSE' END AS direction,
    CAST(occurredAt AS TIMESTAMP(3)) AS occurred_at,
    `body` AS `body`,
    bodyStatus AS body_status,
    contentType AS content_type,
    byteCount AS byte_count,
    CASE WHEN eventType = 'WORKFLOW_STARTED' THEN requestUrl END AS request_url,
    CASE WHEN eventType = 'WORKFLOW_STARTED' THEN requestHeaders END AS request_headers,
    CASE WHEN eventType = 'PAYLOAD' THEN responseHeaders END AS response_headers
FROM monitor_kafka
WHERE bodyFormat = 'TEXT'
  AND (eventType = 'WORKFLOW_STARTED'
       OR (eventType = 'PAYLOAD' AND nodeKind = 'WORKFLOW' AND direction = 'RESPONSE'));
