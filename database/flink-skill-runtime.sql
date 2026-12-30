-- 每段 SELECT 分别配置为一个 SQL 转换，按注释设置 result_table_name。
-- result_table_name = "filtered"
SELECT
    1 AS schema_version,
    GET_JSON_OBJECT(input, '$.bbkId') as bbk_id,
    GET_JSON_OBJECT(input, '$.traceId') as trace_id,
    GET_JSON_OBJECT(input, '$.agentId') as agent_id,
    GET_JSON_OBJECT(input, '$.agentVersion') as agent_version,
    GET_JSON_OBJECT(input, '$.batchId') as batch_id,
    GET_JSON_OBJECT(input, '$.parentAttemptId') as parent_attempt_id,
    GET_JSON_OBJECT(input, '$.attemptId') as attempt_id,
    GET_JSON_OBJECT(input, '$.sapId') as sap_id,
    GET_JSON_OBJECT(input, '$.source') as source,
    GET_JSON_OBJECT(input, '$.isEntry') as entry_flag,
    metadataKey as node_id,
    metadataName as node_name,
    input,
    JSON_TO_MAP_ARRAY (output) as output,
    JSON_TO_MAP_ARRAY (output) [2] ['outputData'] as secondNodeOutput,
    FROM_UNIXTIME_MS (inTime) as inTime,
    FROM_UNIXTIME_MS (outTime) as outTime,
    SUBSTRING(FROM_UNIXTIME_MS (inTime), 1, 10) as eventDate,
    outTime - inTime as costTimeTotal,
    errorMsg,
    LOWER(T2.workflow_type) as task_type,
    inputToken,
    outputToken,
    usedTokens
FROM aiFactoryLogs as T1
INNER JOIN api_workflow FOR SYSTEM_TIME AS OF T1.aiFactoryLogs_proctime as T2
    ON T1.metadataKey = T2.workflow_id AND T2.enabled = 1
WHERE T1.debug IS FALSE AND T1.applicationId = '07c1cda53';

-- result_table_name = "events"
SELECT
    COALESCE(bbk_id, secondNodeOutput['bbkId']) as bbk_id,
    COALESCE(trace_id, secondNodeOutput['traceId']) as trace_id,
    COALESCE(agent_id, secondNodeOutput['agentId']) as agent_id,
    COALESCE(agent_version, secondNodeOutput['agentVersion']) as agent_version,
    COALESCE(batch_id, secondNodeOutput['batchId']) as batch_id,
    COALESCE( parent_attempt_id, secondNodeOutput['parentAttemptId'] ) as parent_attempt_id,
    COALESCE(attempt_id, secondNodeOutput['attemptId']) as attempt_id,
    COALESCE(sap_id, secondNodeOutput['sapId']) as sap_id,
    CASE LOWER(TRIM(COALESCE(entry_flag, secondNodeOutput['isEntry'])))
        WHEN 'true' THEN 1 WHEN '1' THEN 1 WHEN 'false' THEN 0 WHEN '0' THEN 0 ELSE NULL
    END AS is_entry,
    IF ( COALESCE(source, TRIM(secondNodeOutput['source']), '') IN ('PRODUCTION', 'PROD', ''), 'PROD', 'DEBUG' ) AS source,
    schema_version,
    node_id,
    node_name,
    input,
    output,
    inTime,
    outTime,
    eventDate,
    costTimeTotal,
    status,
    errorMsg,
    task_type,
    inputToken,
    outputToken,
    usedTokens
FROM (
    SELECT
        IF(is_blank_str(bbk_id), CAST(NULL AS STRING), bbk_id) AS bbk_id,
        IF(is_blank_str(trace_id), CAST(NULL AS STRING), trace_id) AS trace_id,
        IF(is_blank_str(agent_id), CAST(NULL AS STRING), agent_id) AS agent_id,
        IF(is_blank_str(agent_version), CAST(NULL AS STRING), agent_version) AS agent_version,
        IF(is_blank_str(batch_id), CAST(NULL AS STRING), batch_id) AS batch_id,
        IF(is_blank_str(parent_attempt_id), CAST(NULL AS STRING), parent_attempt_id) AS parent_attempt_id,
        IF(is_blank_str(attempt_id), CAST(NULL AS STRING), attempt_id) AS attempt_id,
        IF(is_blank_str(sap_id), CAST(NULL AS STRING), sap_id) AS sap_id,
        IF(is_blank_str(entry_flag), CAST(NULL AS STRING), entry_flag) AS entry_flag,
        IF(is_blank_str(source), CAST(NULL AS STRING), source) AS source,
        IF ( GET_JSON_OBJECT(secondNodeOutput, '$[0]') <> '', JSON_TO_MAP_ARRAY (secondNodeOutput) [1], JSON_TO_MAP ('{}') ) as secondNodeOutput,
        schema_version,
        IF ( task_type = 'module', /* 计算模块的节点ID */ CONCAT( node_id, '_', GET_JSON_OBJECT(input, '$.moduleConfig.agentId') ), node_id ) as node_id,
        IF ( task_type = 'module', /* 计算模块的节点名称 */ COALESCE( GET_JSON_OBJECT(input, '$.moduleConfig.agentNm'), node_name ), node_name ) as node_name,
        input,
        output[CARDINALITY(output)] ['outputData'] as output,
        inTime,
        outTime,
        eventDate,
        costTimeTotal,
        output[CARDINALITY(output)] ['status'] as status,
        errorMsg,
        inputToken,
        outputToken,
        usedTokens,
        task_type
    FROM filtered
);

-- result_table_name = "interface_monitor_event"
SELECT
    schema_version,
    bbk_id,
    trace_id,
    agent_id,
    batch_id,
    parent_attempt_id,
    attempt_id,
    sap_id,
    source,
    is_entry,
    node_id,
    node_name,
    'WORKFLOW' AS metric_scope,
    'START' AS event_phase,
    CONCAT(attempt_id, '-START') AS event_id,
    inTime AS occurred_at,
    inTime AS started_at,
    '' AS error_code,
    '' AS outcome,
    '' AS failure_kind,
    '' as error_message,
    CAST(NULL AS BIGINT) AS elapsed_millis,
    task_type,
    inputToken AS tokens,
    '' as cache_result,
    UDF_DATE_FORMAT (inTime, 'yyyy-MM-dd', 'yyyy-MM-dd HH:mm:ss.SSS') as occurred_date,
    agent_version
FROM events
UNION ALL
SELECT
    schema_version,
    bbk_id,
    trace_id,
    agent_id,
    batch_id,
    parent_attempt_id,
    attempt_id,
    sap_id,
    source,
    is_entry,
    node_id,
    node_name,
    'WORKFLOW' AS metric_scope,
    'FINISH' AS event_phase,
    CONCAT(attempt_id, '-FINISH') AS event_id,
    outTime AS occurred_at,
    inTime AS started_at,
    IF (status <> 'DONE', status, '') AS error_code,
    IF (status <> 'DONE', 'FAILURE', 'SUCCESS') AS outcome,
    IF (status <> 'DONE', 'BUSINESS', '') AS failure_kind,
    errorMsg as error_message,
    costTimeTotal AS elapsed_millis,
    task_type,
    outputToken AS tokens,
    CASE GET_JSON_OBJECT(output, '$.cacheHit')
        WHEN 'true' THEN 'HIT'
        WHEN 'false' THEN 'MISS'
        ELSE ''
    END AS cache_result,
    UDF_DATE_FORMAT (outTime, 'yyyy-MM-dd', 'yyyy-MM-dd HH:mm:ss.SSS') as occurred_date,
    agent_version
FROM events;

-- result_table_name = "interface_monitor_payload"
SELECT
    schema_version,
    bbk_id,
    trace_id,
    agent_id,
    batch_id,
    parent_attempt_id,
    attempt_id,
    sap_id,
    source,
    node_id,
    node_name,
    'WORKFLOW' AS node_kind,
    'REQUEST' AS direction,
    eventDate AS batch_date,
    inTime AS occurred_at,
    CASE WHEN `input` IS NULL THEN 'NOT_CAPTURED' WHEN `input` = '' THEN 'EMPTY' ELSE 'CAPTURED' END AS `body_status`,
    octet_length(`input`) AS byte_count,
    `input` AS `body`
FROM events
UNION ALL
SELECT
    schema_version,
    bbk_id,
    trace_id,
    agent_id,
    batch_id,
    parent_attempt_id,
    attempt_id,
    sap_id,
    source,
    node_id,
    node_name,
    'WORKFLOW' AS node_kind,
    'RESPONSE' AS direction,
    eventDate AS batch_date,
    outTime AS occurred_at,
    CASE WHEN `output` IS NULL THEN 'NOT_CAPTURED' WHEN `output` = '' THEN 'EMPTY' ELSE 'CAPTURED' END AS `body_status`,
    octet_length(`output`) AS byte_count,
    `output` AS `body`
FROM events;
