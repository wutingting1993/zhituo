-- ClickHouse 22.3.2.1。工作流和外部服务链路日志埋点参考。
-- 第 1 节为迁移 SQL，第 2、3 节为联调示例，第 4 节为查询验收。
-- 示例中的 ID、时间和正文均为演示值。实际由业务代码采集，通过现有 Kafka 链路写入。
-- 发起方在第一次调用前用 CUuid.nextId() 生成 batchId，同一次客户级执行一直透传该值以及 traceId。
-- 每次实际下游 HTTP 调用生成一个 attemptId。START、FINISH 和两条正文快照共用 attemptId。
-- 子节点的 parentAttemptId 等于直接调用方的 attemptId。入口工作流填 NULL。
-- START 和 FINISH 各有一个 eventId，同一消息重发保留 eventId 和原发生时间。业务调用重试生成新的 attemptId。

-- 1. 迁移。集群部署时，在持有对应表的节点应用迁移，或按目标集群发布流程加 ON CLUSTER。
-- 普通事件沿用 attempt_id。批量 HTTP 的开始和结束使用新增的独立 attempt_id。正文表沿用现有字段。
-- metric_scope 和 node_kind 为字符串列，新增取值直接由写入端提供。
ALTER TABLE LQ13_DataGovernance.interface_monitor_event
    ADD COLUMN IF NOT EXISTS node_id Nullable(String) COMMENT '工作流定义 ID 或稳定的服务操作标识',
    ADD COLUMN IF NOT EXISTS node_name Nullable(String) COMMENT '执行时的工作流名称或服务操作名称',
    ADD COLUMN IF NOT EXISTS parent_attempt_id Nullable(String) COMMENT '直接父节点的执行标识，入口或旧记录为空';

ALTER TABLE LQ13_DataGovernance.interface_monitor_event_all
    ADD COLUMN IF NOT EXISTS node_id Nullable(String) COMMENT '工作流定义 ID 或稳定的服务操作标识',
    ADD COLUMN IF NOT EXISTS node_name Nullable(String) COMMENT '执行时的工作流名称或服务操作名称',
    ADD COLUMN IF NOT EXISTS parent_attempt_id Nullable(String) COMMENT '直接父节点的执行标识，入口或旧记录为空';

ALTER TABLE LQ13_DataGovernance.interface_monitor_batch_event
    ADD COLUMN IF NOT EXISTS attempt_id Nullable(String) COMMENT '单次批量 HTTP 调用标识，旧记录为空',
    ADD COLUMN IF NOT EXISTS parent_attempt_id Nullable(String) COMMENT '发起本次批量 HTTP 调用的节点执行标识';

ALTER TABLE LQ13_DataGovernance.interface_monitor_batch_event_all
    ADD COLUMN IF NOT EXISTS attempt_id Nullable(String) COMMENT '单次批量 HTTP 调用标识，旧记录为空',
    ADD COLUMN IF NOT EXISTS parent_attempt_id Nullable(String) COMMENT '发起本次批量 HTTP 调用的节点执行标识';

-- 2. 事件写入。示例按 api-config 的部署表字段编写，zhituo 的本地样例表字段有差异。
-- 部署表的 occurred_date 取 occurred_at 的北京时间日期，started_at 在同一次调用的两条事件上相同。
-- 外部节点使用 node_id 表示业务对象，interface_id、execution_id、cache_result 留空。
-- agent_id 未知时用空串，agent_version 和 bbk_id 未采集时用 NULL，source 为 DEBUG 表示调试，PROD 或空串表示正式。
-- schema_version 示例为 1，实际填采集消息使用的契约版本。
-- START 的 outcome 为空，elapsed_millis 为 NULL。FINISH 写 SUCCESS、FAILURE 或 CANCELLED。
-- 超时示例使用 FAILURE / TIMEOUT。HTTP 状态码仅在实际收到 HTTP 响应时填写。
-- 同批入口工作流及其子工作流各调用一次批量 HTTP。风险服务和第二次批量 HTTP 同属于子工作流。
-- 示例故意先写入口工作流 FINISH，演示乱序也可查询。
INSERT INTO LQ13_DataGovernance.interface_monitor_event
    (event_id, schema_version, occurred_at, occurred_date, batch_id, trace_id,
     execution_id, attempt_id, interface_id, agent_id, agent_version, bbk_id, source,
     metric_scope, event_phase, started_at, outcome, failure_kind, elapsed_millis,
     cache_result, http_status, error_code, error_message, node_id, node_name, parent_attempt_id)
VALUES
    ('demo-wf-finish', 1, '2026-12-16 00:00:01.000', '2026-12-16', 'demo-batch-101', 'demo-trace-01',
     '', 'demo-wf-attempt-01', '', '', NULL, NULL, 'PROD',
     'WORKFLOW', 'FINISH', '2026-12-15 23:59:58.100', 'SUCCESS', '', 2900,
     '', NULL, NULL, NULL, 'wf-customer-review', '客户核验工作流', NULL),
    ('demo-wf-start', 1, '2026-12-15 23:59:58.100', '2026-12-15', 'demo-batch-101', 'demo-trace-01',
     '', 'demo-wf-attempt-01', '', '', NULL, NULL, 'PROD',
     'WORKFLOW', 'START', '2026-12-15 23:59:58.100', '', '', NULL,
     '', NULL, NULL, NULL, 'wf-customer-review', '客户核验工作流', NULL),
    ('demo-wf-child-start', 1, '2026-12-15 23:59:58.700', '2026-12-15', 'demo-batch-101', 'demo-trace-01',
     '', 'demo-wf-child-01', '', '', NULL, NULL, 'PROD',
     'WORKFLOW', 'START', '2026-12-15 23:59:58.700', '', '', NULL,
     '', NULL, NULL, NULL, 'wf-risk-review', '风险复核子工作流', 'demo-wf-attempt-01'),
    ('demo-wf-child-finish', 1, '2026-12-16 00:00:00.850', '2026-12-16', 'demo-batch-101', 'demo-trace-01',
     '', 'demo-wf-child-01', '', '', NULL, NULL, 'PROD',
     'WORKFLOW', 'FINISH', '2026-12-15 23:59:58.700', 'SUCCESS', '', 2150,
     '', NULL, NULL, NULL, 'wf-risk-review', '风险复核子工作流', 'demo-wf-attempt-01'),
    ('demo-svc-start', 1, '2026-12-15 23:59:59.900', '2026-12-15', 'demo-batch-101', 'demo-trace-01',
     '', 'demo-svc-attempt-01', '', '', NULL, NULL, 'PROD',
     'SERVICE', 'START', '2026-12-15 23:59:59.900', '', '', NULL,
     '', NULL, NULL, NULL, 'risk-service.check', '风险服务检查', 'demo-wf-child-01'),
    ('demo-svc-finish', 1, '2026-12-16 00:00:00.400', '2026-12-16', 'demo-batch-101', 'demo-trace-01',
     '', 'demo-svc-attempt-01', '', '', NULL, NULL, 'PROD',
     'SERVICE', 'FINISH', '2026-12-15 23:59:59.900', 'FAILURE', 'TIMEOUT', 500,
     '', NULL, 'TIMEOUT', '服务处理超时', 'risk-service.check', '风险服务检查', 'demo-wf-child-01'),
    ('demo-exec-02-start', 1, '2026-12-16 00:00:00.450', '2026-12-16', 'demo-batch-101', 'demo-trace-01',
     'demo-exec-02', NULL, 'risk-profile', '', NULL, NULL, 'PROD',
     'EXECUTION', 'START', '2026-12-16 00:00:00.450', '', '', NULL,
     '', NULL, NULL, NULL, NULL, NULL, 'demo-http-attempt-02'),
    ('demo-exec-02-finish', 1, '2026-12-16 00:00:00.750', '2026-12-16', 'demo-batch-101', 'demo-trace-01',
     'demo-exec-02', NULL, 'risk-profile', '', NULL, NULL, 'PROD',
     'EXECUTION', 'FINISH', '2026-12-16 00:00:00.450', 'SUCCESS', '', 300,
     'MISS', NULL, NULL, NULL, NULL, NULL, 'demo-http-attempt-02'),
    ('demo-downstream-02-start', 1, '2026-12-16 00:00:00.500', '2026-12-16', 'demo-batch-101', 'demo-trace-01',
     'demo-exec-02', 'demo-downstream-02', 'risk-profile', '', NULL, NULL, 'PROD',
     'DOWNSTREAM', 'START', '2026-12-16 00:00:00.500', '', '', NULL,
     '', NULL, NULL, NULL, NULL, NULL, 'demo-exec-02'),
    ('demo-downstream-02-finish', 1, '2026-12-16 00:00:00.720', '2026-12-16', 'demo-batch-101', 'demo-trace-01',
     'demo-exec-02', 'demo-downstream-02', 'risk-profile', '', NULL, NULL, 'PROD',
     'DOWNSTREAM', 'FINISH', '2026-12-16 00:00:00.500', 'SUCCESS', '', 220,
     '', 200, NULL, NULL, NULL, NULL, 'demo-exec-02');

-- 批次事件表的 occurred_date 由表生成。两次 HTTP 调用分别配对自己的 START 和 FINISH。
INSERT INTO LQ13_DataGovernance.interface_monitor_batch_event
    (event_id, schema_version, batch_id, trace_id, occurred_at, entrypoint, agent_id, event_phase,
     outcome, elapsed_millis, latency_scope, http_status, attempt_id, parent_attempt_id)
VALUES
    ('demo-http-01-start', 2, 'demo-batch-101', 'demo-trace-01', '2026-12-15 23:59:59.000', '/batch-query', '', 'START',
     '', NULL, 'HTTP', NULL, 'demo-http-attempt-01', 'demo-wf-attempt-01'),
    ('demo-http-01-finish', 2, 'demo-batch-101', 'demo-trace-01', '2026-12-15 23:59:59.400', '/batch-query', '', 'FINISH',
     'SUCCESS', 400, 'HTTP', 200, 'demo-http-attempt-01', 'demo-wf-attempt-01'),
    ('demo-http-02-start', 2, 'demo-batch-101', 'demo-trace-01', '2026-12-16 00:00:00.420', '/batch-query', '', 'START',
     '', NULL, 'HTTP', NULL, 'demo-http-attempt-02', 'demo-wf-child-01'),
    ('demo-http-02-finish', 2, 'demo-batch-101', 'demo-trace-01', '2026-12-16 00:00:00.780', '/batch-query', '', 'FINISH',
     'SUCCESS', 360, 'HTTP', 200, 'demo-http-attempt-02', 'demo-wf-child-01');

-- 3. 正文写入。外部节点的 batch_date 取该次调用开始日，北京时间，请求和响应使用同一天。
-- node_kind 与事件的 metric_scope 一致，node_id、batch_id、trace_id、attempt_id 与事件一致。
-- CAPTURED 的 byte_count 是实际入库的脱敏正文 UTF-8 字节数。已知空正文用 EMPTY、空字符串和 0。
-- 未采集用 NOT_CAPTURED。超时等明确没有响应正文时可写 NOT_RECEIVED，正文为 NULL。
-- 仅在有可存的 HTTP 元数据时填写 URL 和头部，入库前按现有规则脱敏。
INSERT INTO LQ13_DataGovernance.interface_monitor_payload
    (batch_date, batch_id, trace_id, node_kind, node_id, attempt_id, execution_id,
     direction, occurred_at, body, body_status, content_type, byte_count,
     request_url, request_headers, response_headers)
VALUES
    ('2026-12-15', 'demo-batch-101', 'demo-trace-01', 'WORKFLOW', 'wf-customer-review', 'demo-wf-attempt-01', NULL,
     'REQUEST', '2026-12-15 23:59:58.100', '{"mode":"check"}', 'CAPTURED', 'application/json', 16,
     NULL, NULL, NULL),
    ('2026-12-15', 'demo-batch-101', 'demo-trace-01', 'WORKFLOW', 'wf-customer-review', 'demo-wf-attempt-01', NULL,
     'RESPONSE', '2026-12-16 00:00:01.000', '{"ok":true}', 'CAPTURED', 'application/json', 11,
     NULL, NULL, NULL),
    ('2026-12-15', 'demo-batch-101', 'demo-trace-01', 'SERVICE', 'risk-service.check', 'demo-svc-attempt-01', NULL,
     'REQUEST', '2026-12-15 23:59:59.900', '{}', 'CAPTURED', 'application/json', 2,
     NULL, NULL, NULL),
    ('2026-12-15', 'demo-batch-101', 'demo-trace-01', 'SERVICE', 'risk-service.check', 'demo-svc-attempt-01', NULL,
     'RESPONSE', '2026-12-16 00:00:00.400', NULL, 'NOT_RECEIVED', NULL, NULL,
     NULL, NULL, NULL),
    ('2026-12-15', 'demo-batch-101', 'demo-trace-01', 'HTTP', '/batch-query', 'demo-http-attempt-01', NULL,
     'REQUEST', '2026-12-15 23:59:59.000', '{"call":1}', 'CAPTURED', 'application/json', 10,
     NULL, NULL, NULL),
    ('2026-12-15', 'demo-batch-101', 'demo-trace-01', 'HTTP', '/batch-query', 'demo-http-attempt-01', NULL,
     'RESPONSE', '2026-12-15 23:59:59.400', '{"result":1}', 'CAPTURED', 'application/json', 12,
     NULL, NULL, NULL),
    ('2026-12-16', 'demo-batch-101', 'demo-trace-01', 'HTTP', '/batch-query', 'demo-http-attempt-02', NULL,
     'REQUEST', '2026-12-16 00:00:00.420', '{"call":2}', 'CAPTURED', 'application/json', 10,
     NULL, NULL, NULL),
    ('2026-12-16', 'demo-batch-101', 'demo-trace-01', 'HTTP', '/batch-query', 'demo-http-attempt-02', NULL,
     'RESPONSE', '2026-12-16 00:00:00.780', '{"result":2}', 'CAPTURED', 'application/json', 12,
     NULL, NULL, NULL);

-- 4. 联调验收。详情以选中的 batch_id 为关联键，trace_id 一致性和可访问批次由查询端校验。
-- 查询时间范围覆盖前置工作流和跨日终态。内部接口以 execution_id 作为节点 ID。
-- snapshot_date 随详情返回。历史 HTTP、UPSTREAM 快照继续用现有的批次开始日口径，新下游快照使用 DOWNSTREAM。
SELECT DISTINCT event_id, batch_id, trace_id, metric_scope,
       if(metric_scope = 'EXECUTION', execution_id, attempt_id) AS node_attempt_id, parent_attempt_id, node_id, node_name,
       event_phase, occurred_at, toDate(started_at) AS snapshot_date,
       outcome, elapsed_millis, failure_kind, http_status, error_code, error_message
FROM LQ13_DataGovernance.interface_monitor_event_all FINAL
WHERE occurred_date BETWEEN toDate('2026-12-15') AND toDate('2026-12-16')
  AND batch_id = 'demo-batch-101'
  AND trace_id = 'demo-trace-01'
  AND metric_scope IN ('WORKFLOW', 'SERVICE', 'EXECUTION', 'DOWNSTREAM', 'UPSTREAM')
ORDER BY occurred_at, event_id;

-- 两次 HTTP 调用保留不同的 attempt_id，并分别挂到入口、子工作流。
SELECT event_id, attempt_id, parent_attempt_id, event_phase, occurred_at, http_status
FROM LQ13_DataGovernance.interface_monitor_batch_event_all FINAL
WHERE occurred_date BETWEEN toDate('2026-12-15') AND toDate('2026-12-16')
  AND batch_id = 'demo-batch-101'
  AND trace_id = 'demo-trace-01'
ORDER BY occurred_at, event_id;

-- 预期工作流快照返回请求和响应各一条。响应发生于次日，仍使用节点开始日定位。
SELECT direction, body_status, content_type, byte_count, body, occurred_at
FROM LQ13_DataGovernance.interface_monitor_payload_all FINAL
WHERE batch_date = toDate('2026-12-15')
  AND batch_id = 'demo-batch-101'
  AND trace_id = 'demo-trace-01'
  AND node_kind = 'WORKFLOW'
  AND attempt_id = 'demo-wf-attempt-01'
ORDER BY direction;

-- 采集接入说明。事件 Kafka 映射须新增 WORKFLOW_STARTED、WORKFLOW_FINISHED、SERVICE_STARTED、SERVICE_FINISHED，
-- 并透传 nodeId、nodeName。一条 WORKFLOW_STARTED 或 SERVICE_STARTED 同时写开始事件和 REQUEST 快照。
-- 事件、批量 HTTP 阶段通过 parentAttemptId 保留父子关系。HTTP 快照里的 attemptId 使用本次 HTTP 调用 ID。
-- Flink 由开始事件类型推导 node_kind，请求方向固定为 REQUEST。外部响应仍发 PAYLOAD / TEXT，方向为 RESPONSE。
-- 放量前核对现有接口统计消费者仅接收 EXECUTION、DOWNSTREAM（并兼容历史 UPSTREAM），避免外部链路日志参与接口统计。
