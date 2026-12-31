-- 仅向本机联调库写入。先按 clickhouse-runtime-incremental.sql 建表。
-- 同一个 Trace 包含两个批次。第一批次有跨日工作流和晚于引擎的服务失败，第二批次有独立服务节点。
INSERT INTO LQ13_DataGovernance.interface_monitor_batch_event_all_v2
    (event_id, schema_version, batch_id, trace_id, occurred_at, entrypoint, agent_id, event_phase, outcome,
     elapsed_millis, latency_scope, business_outcome, http_status, write_outcome)
VALUES
    ('external-trace-qa-a-start', 2, 'external-trace-qa-a', 'external-trace-qa', '2026-12-15 00:00:00.200', '/batch-query', '', 'START', '', NULL, 'HTTP', NULL, NULL, NULL),
    ('external-trace-qa-a-finish', 2, 'external-trace-qa-a', 'external-trace-qa', '2026-12-15 00:00:00.500', '/batch-query', '', 'FINISH', 'SUCCESS', 300, 'HTTP', 'SUCCESS', 200, 'WRITTEN'),
    ('external-trace-qa-b-start', 2, 'external-trace-qa-b', 'external-trace-qa', '2026-12-15 00:00:02.100', '/batch-query', '', 'START', '', NULL, 'HTTP', NULL, NULL, NULL),
    ('external-trace-qa-b-finish', 2, 'external-trace-qa-b', 'external-trace-qa', '2026-12-15 00:00:02.300', '/batch-query', '', 'FINISH', 'SUCCESS', 200, 'HTTP', 'SUCCESS', 200, 'WRITTEN');

INSERT INTO LQ13_DataGovernance.interface_monitor_event_all_v2
    (event_id, batch_id, trace_id, occurred_at, started_at, metric_scope, event_phase, outcome,
     attempt_id, elapsed_millis, http_status, error_code, error_message, node_id, node_name)
VALUES
    ('external-qa-workflow-finish', 'external-trace-qa-a', 'external-trace-qa', '2026-12-15 00:00:00.100', '2026-12-14 23:59:58.100', 'WORKFLOW', 'FINISH', 'SUCCESS', 'qa-workflow', 2000, 200, NULL, NULL, 'customer-review', '前置核验工作流'),
    ('external-qa-workflow-start', 'external-trace-qa-a', 'external-trace-qa', '2026-12-14 23:59:58.100', '2026-12-14 23:59:58.100', 'WORKFLOW', 'START', '', 'qa-workflow', NULL, NULL, NULL, NULL, 'customer-review', '前置核验工作流'),
    ('external-qa-service-a-start', 'external-trace-qa-a', 'external-trace-qa', '2026-12-15 00:00:00.800', '2026-12-15 00:00:00.800', 'SERVICE', 'START', '', 'qa-service-a', NULL, NULL, NULL, NULL, 'risk.check', '异步风险服务'),
    ('external-qa-service-a-finish', 'external-trace-qa-a', 'external-trace-qa', '2026-12-15 00:00:01.050', '2026-12-15 00:00:00.800', 'SERVICE', 'FINISH', 'FAILURE', 'qa-service-a', 250, 500, 'INTERNAL_ERROR', '服务内部错误', 'risk.check', '异步风险服务'),
    ('external-qa-service-b-start', 'external-trace-qa-b', 'external-trace-qa', '2026-12-15 00:00:02.200', '2026-12-15 00:00:02.200', 'SERVICE', 'START', '', 'qa-service-b', NULL, NULL, NULL, NULL, 'risk.check', '第二批次服务');

INSERT INTO LQ13_DataGovernance.interface_monitor_payload_all_v2
    (batch_date, batch_id, trace_id, node_kind, node_id, attempt_id, direction, occurred_at,
     body, body_status, content_type, byte_count, request_url, request_headers, response_headers)
VALUES
    ('2026-12-14', 'external-trace-qa-a', 'external-trace-qa', 'WORKFLOW', 'customer-review', 'qa-workflow', 'REQUEST',
     '2026-12-14 23:59:58.100', '{"mode":"check"}', 'CAPTURED', 'application/json', 16,
     'https://workflow.example/review', '{"Accept":["application/json"]}', NULL),
    ('2026-12-14', 'external-trace-qa-a', 'external-trace-qa', 'WORKFLOW', 'customer-review', 'qa-workflow', 'RESPONSE',
     '2026-12-15 00:00:00.100', '{"ok":true}', 'CAPTURED', 'application/json', 11,
     NULL, NULL, '{"Content-Type":["application/json"]}'),
    ('2026-12-15', 'external-trace-qa-a', 'external-trace-qa', 'SERVICE', 'risk.check', 'qa-service-a', 'REQUEST',
     '2026-12-15 00:00:00.800', '{}', 'CAPTURED', 'application/json', 2,
     'https://service.example/check', '{"Accept":["application/json"]}', NULL),
    ('2026-12-15', 'external-trace-qa-a', 'external-trace-qa', 'SERVICE', 'risk.check', 'qa-service-a', 'RESPONSE',
     '2026-12-15 00:00:01.050', '{"code":"INTERNAL_ERROR"}', 'CAPTURED', 'application/json', 25,
     NULL, NULL, '{"Content-Type":["application/json"]}');
