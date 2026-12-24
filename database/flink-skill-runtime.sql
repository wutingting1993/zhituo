-- 替换单消息事件 SELECT，列名绑定 interface_monitor_event Sink，保留原正文 Sink。
-- workflow_kafka 每条完成消息一个工作流。所有 ID、名称、结果、错误、时间为 STRING，
-- 时间 yyyy-MM-dd HH:mm:ss.SSS 上海时区。isEntry BOOLEAN，elapsedMillis/inputTokens/outputTokens BIGINT。
-- modules ARRAY<ROW<moduleEventId STRING,moduleKey STRING,moduleName STRING,moduleStart STRING,
-- moduleEnd STRING,moduleMillis BIGINT,moduleInput BIGINT,moduleOutput BIGINT,moduleCache STRING,moduleOutcome STRING>>
-- modules 仅含白名单内实际执行的模块。报告命中传空数组。事件基准 ID 由上游生成且全局唯一。
-- task_type 只标记入口和模块，内部工作流按同一 batch 归属，避免把内部失败当成入口结果。
WITH calls AS (
 SELECT eventId AS eid, traceId, batchId, attemptId, parentAttemptId AS parentId, agentId, agentVersion,
        bbkId, sapId, channel, 'WORKFLOW' AS scopeName, nodeId AS codeId, nodeName AS title,
        CASE WHEN isEntry THEN UPPER(taskType) ELSE '' END AS category,
        startedAt AS beginTime, finishedAt AS endTime, elapsedMillis AS durationMs,
        inputTokens AS inCount, outputTokens AS outCount, outcome AS resultCode,
        CASE WHEN isEntry AND UPPER(taskType)='PLAN' THEN reportCache ELSE '' END AS hit,
        failureKind AS reason, errorCode AS err, errorMessage AS detail
 FROM workflow_kafka
 UNION ALL
 SELECT moduleEventId, traceId, batchId, attemptId, CAST(NULL AS STRING), agentId, agentVersion,
        bbkId, sapId, channel, 'WORKFLOW', moduleKey, moduleName, 'MODULE',
        moduleStart, moduleEnd, moduleMillis, moduleInput, moduleOutput, moduleOutcome,
        moduleCache, '', CAST(NULL AS STRING), CAST(NULL AS STRING)
 FROM workflow_kafka CROSS JOIN UNNEST(modules) AS m(moduleEventId,moduleKey,moduleName,moduleStart,
      moduleEnd,moduleMillis,moduleInput,moduleOutput,moduleCache,moduleOutcome)
 WHERE UPPER(taskType)='PLAN'
), phases AS (
 SELECT eid, traceId, batchId, attemptId, parentId, agentId, agentVersion, bbkId, sapId, channel,
        scopeName, codeId, title, category, beginTime, durationMs, inCount, outCount, resultCode,
        hit, reason, err, detail, 'START' AS phaseName, beginTime AS eventTime
 FROM calls
 UNION ALL
 SELECT eid, traceId, batchId, attemptId, parentId, agentId, agentVersion, bbkId, sapId, channel,
        scopeName, codeId, title, category, beginTime, durationMs, inCount, outCount, resultCode,
        hit, reason, err, detail, 'FINISH', endTime
 FROM calls
)
SELECT CONCAT(eid,'-',phaseName) AS event_id, CAST(1 AS INT) AS schema_version,
 CAST(eventTime AS TIMESTAMP(3)) AS occurred_at, CAST(SUBSTRING(eventTime,1,10) AS DATE) AS occurred_date,
 batchId AS batch_id, traceId AS trace_id, '' AS execution_id, attemptId AS attempt_id,
 '' AS interface_id, COALESCE(agentId,'') AS agent_id, agentVersion AS agent_version,
 bbkId AS bbk_id, sapId AS sap_id, COALESCE(channel,'OTHER') AS `source`,
 scopeName AS metric_scope, phaseName AS event_phase, CAST(beginTime AS TIMESTAMP(3)) AS started_at,
 CASE WHEN phaseName='START' THEN '' ELSE resultCode END AS outcome,
 CASE WHEN phaseName='FINISH' THEN COALESCE(reason,'') ELSE '' END AS failure_kind,
 CASE WHEN phaseName='FINISH' THEN durationMs END AS elapsed_millis,
 CASE WHEN phaseName='FINISH' THEN COALESCE(hit,'') ELSE '' END AS cache_result,
 CAST(NULL AS INT) AS http_status, CASE WHEN phaseName='FINISH' THEN err END AS error_code,
 CASE WHEN phaseName='FINISH' THEN detail END AS error_message, codeId AS node_id, title AS node_name,
 parentId AS parent_attempt_id, category AS task_type,
 CASE WHEN phaseName='START' THEN inCount ELSE outCount END AS tokens
FROM phases;
