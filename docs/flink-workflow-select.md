# 工作流数据通过 Flink 接入 ClickHouse

Kafka 工作流消息通过两段 Flink SQL 分别写入 `LQ13_DataGovernance` 库的事件表和正文快照表。脚本只包含 SELECT，写入目标由 Flink 平台配置。

## 选择接入方式

如果一条消息同时包含工作流输入、输出和执行结果，请使用文末的[单条消息拆分脚本](../database/flink-workflow-single-message-select.sql)。如果开始、结束和响应分别上报，使用下方分阶段脚本。同一批数据只选一种方式。

## 分阶段消息分流

| Kafka 消息 | CK 目标表 | 写入内容 |
| --- | --- | --- |
| `WORKFLOW_STARTED` | `interface_monitor_event` | 工作流开始事件 START |
| `WORKFLOW_STARTED` | `interface_monitor_payload` | 请求快照 REQUEST |
| `WORKFLOW_FINISHED` | `interface_monitor_event` | 工作流结束事件 FINISH |
| `PAYLOAD` 且 `nodeKind=WORKFLOW`、`direction=RESPONSE` | `interface_monitor_payload` | 响应快照 RESPONSE |

开始消息需同时进入两条写入路径。请求和响应快照均要求 `bodyFormat=TEXT`。工作流无需写入引擎的批量 HTTP 事件表。

## Flink 配置

1. 将 `monitor_kafka` 替换为实际 Kafka 源表名。源表需按[工作流消息规范](interface-monitor-external-trace-fields.md)将 UTF-8 JSON 解析为平铺的驼峰字段。如果源表只提供原始 JSON 字符串，需先提取字段。可选字段也要在源表中声明，消息缺失时读取为 NULL。
2. 将第一段 SELECT 绑定到事件表 Sink（26 列），第二段绑定到正文快照表 Sink（16 列）。按下方输出顺序配置目标列。
3. 时间按北京时间处理，保留毫秒精度。对照[部署 SQL 样例](../database/clickhouse-monitor-external-trace.sql)确认目标表已有工作流字段。

## 关键字段

| 字段 | 处理规则 |
| --- | --- |
| `metric_scope`、`node_kind` | 固定为 WORKFLOW |
| `source` | 运行环境。调试填 DEBUG，正式填 PROD 或空串。源列为可空 STRING，未提供时写空串，两个阶段保持相同 |
| `batch_id`、`trace_id` | 透传同一次客户级执行的批次 ID 和链路 ID |
| `attempt_id` | 同一次工作流执行的开始、结束、请求和响应共用，业务重试生成新值 |
| `parent_attempt_id` | 直接调用方的执行 ID，入口工作流可为空 |
| `node_id` | 工作流定义 ID |
| `occurred_date` | 取当前阶段实际发生的北京时间日期 |
| `batch_date` | 取节点开始日期，跨午夜的响应仍沿用开始日 |
| `outcome`、`elapsed_millis` | 开始事件分别填空字符串和 NULL，结束事件取实际结果和耗时 |

## 完整 Flink SQL

[独立 SQL 文件](../database/flink-workflow-select.sql)

```sql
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
    COALESCE(`source`, '') AS `source`,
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
```

## 验证范围

已用 `python3` 静态核对两段 SELECT 的输出列名和顺序，与部署 SQL 样例中的 26 列事件字段和 16 列快照字段一致。尚未在 Flink 环境执行或向 ClickHouse 写入，实际源表字段类型与 Sink 映射仍需联调确认。

## 单条完成消息拆分为四行

将 `workflow_kafka` 替换为只包含工作流完成消息的源表。第一组 UNION ALL 生成 START 和 FINISH，各 26 列。第二组生成 REQUEST 和 RESPONSE，各 16 列。两组分别绑定对应的 CK Sink。开始事件要等完成消息到达后才能展示。

源字段按示例假设，实际字段名需与源表对齐。eventId 必须唯一且重发保持不变，两个阶段分别追加 -START 和 -FINISH。两行均写入 nodeName，四行共用 attemptId。跨日时事件分别按发生日分区，快照都取开始日。

示例未提供的专家信息、失败分类、HTTP 信息和错误详情使用空串或 NULL。若源有这些信息，应映射实际值。正文按 UTF-8 文本计算字节数，无法仅凭 NULL 区分超时未收到和未采集。列清单按部署写入样例核对，不包含查询中出现的 sap_id，需确认目标表允许省略该列。未在 Flink 或 CK 上执行。

```sql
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
```
