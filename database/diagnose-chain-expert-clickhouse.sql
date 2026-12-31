-- ClickHouse 22.3：每次从 SELECT 到分号单独执行。
-- 第 1～4 条：全局替换 '2026-12-17 00:00:00.000' 和 '2026-12-18 00:00:00.000'，北京时间左闭右开。
-- 为覆盖跨日事件，读取至结束时间后两天；第 1 条的分布也包含这两天。
-- 第 2、4 条用于初筛，并非列表 SQL 的完整复现。已知批次时可直接执行第 5 条。

-- 1. 查看各类埋点中专家字段的分布。
SELECT source_table, event_scope, event_phase, count() AS event_count,
    countIf(notEmpty(agent_id)) AS event_count_with_expert,
    uniqExactIf(agent_id, notEmpty(agent_id)) AS expert_count
FROM
(
    SELECT 'interface_monitor_event_all_v2' AS source_table, toString(metric_scope) AS event_scope,
        toString(event_phase) AS event_phase, agent_id
    FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
    WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai'))
            AND addDays(toDate(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')), 2)
        AND occurred_at >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
        AND occurred_at < addDays(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai'), 2)
    UNION ALL
    SELECT 'interface_monitor_batch_event_all_v2', 'HTTP', toString(event_phase), agent_id
    FROM LQ13_DataGovernance.interface_monitor_batch_event_all_v2 FINAL
    WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai'))
            AND addDays(toDate(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')), 2)
        AND occurred_at >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
        AND occurred_at < addDays(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai'), 2)
)
GROUP BY source_table, event_scope, event_phase
ORDER BY source_table, event_scope, event_phase;

-- 2. 查找“链路任一埋点有专家，但当前链路 SQL 的候选埋点没有专家”的链路。
-- 返回结果即为链路列表显示未归属、按该专家筛选不到的高风险记录。
SELECT batch_id, trace_id,
    toString(minIf(node_start, is_root_start)) AS root_started_at,
    arrayStringConcat(arraySort(groupUniqArrayIf(agent_id, notEmpty(agent_id))), ',') AS all_expert_ids,
    arrayStringConcat(arraySort(groupUniqArrayIf(agent_id,
        notEmpty(agent_id) AND current_attribution_candidate)), ',') AS current_candidate_expert_ids,
    arrayStringConcat(arraySort(groupUniqArrayIf(concat(event_scope, '/', event_phase,
        if(is_root_node, '/ROOT', '/NON_ROOT')), notEmpty(agent_id))), ',') AS expert_locations
FROM
(
    SELECT batch_id, assumeNotNull(trace_id) AS trace_id, occurred_at,
        ifNull(started_at, occurred_at) AS node_start, toString(metric_scope) AS event_scope,
        toString(event_phase) AS event_phase, agent_id,
        metric_scope IN ('WORKFLOW', 'SERVICE') AND upper(task_type) != 'MODULE' AND empty(ifNull(parent_attempt_id, '')) AS is_root_node,
        metric_scope IN ('WORKFLOW', 'SERVICE') AND upper(task_type) != 'MODULE' AND empty(ifNull(parent_attempt_id, ''))
            AND event_phase = 'START' AS is_root_start,
        metric_scope IN ('WORKFLOW', 'SERVICE') AND upper(task_type) != 'MODULE' AND empty(ifNull(parent_attempt_id, ''))
            AS current_attribution_candidate
    FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
    WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai'))
            AND addDays(toDate(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')), 2)
        AND occurred_at >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
        AND occurred_at < addDays(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai'), 2)
        AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id)
    UNION ALL
    SELECT batch_id, assumeNotNull(trace_id), occurred_at, occurred_at, 'HTTP', toString(event_phase), agent_id,
        0, 0, event_phase IN ('START', 'FINISH')
    FROM LQ13_DataGovernance.interface_monitor_batch_event_all_v2 FINAL
    WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai'))
            AND addDays(toDate(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')), 2)
        AND occurred_at >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
        AND occurred_at < addDays(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai'), 2)
        AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id)
)
GROUP BY batch_id, trace_id
HAVING countIf(is_root_start) > 0
    AND minIf(node_start, is_root_start) >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
    AND minIf(node_start, is_root_start) < toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')
    AND countIf(notEmpty(agent_id)) > 0
    AND countIf(notEmpty(agent_id) AND current_attribution_candidate) = 0
ORDER BY root_started_at DESC, batch_id, trace_id
LIMIT 1000;

-- 3. 查找同一链路出现多个不同专家 ID 的冲突数据。
-- 若有结果，需要先确认生产业务上的专家选择优先级，不能随机取一个。
SELECT batch_id, trace_id, toString(minIf(node_start, is_root_start)) AS root_started_at,
    arrayStringConcat(arraySort(groupUniqArrayIf(agent_id, notEmpty(agent_id))), ',') AS expert_ids,
    arrayStringConcat(arraySort(groupUniqArrayIf(concat(event_scope, '/', event_phase, '=', agent_id),
        notEmpty(agent_id))), ',') AS expert_locations
FROM
(
    SELECT batch_id, assumeNotNull(trace_id) AS trace_id, occurred_at,
        ifNull(started_at, occurred_at) AS node_start, toString(metric_scope) AS event_scope,
        toString(event_phase) AS event_phase, agent_id,
        metric_scope IN ('WORKFLOW', 'SERVICE') AND upper(task_type) != 'MODULE' AND empty(ifNull(parent_attempt_id, ''))
            AND event_phase = 'START' AS is_root_start
    FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
    WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai'))
            AND addDays(toDate(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')), 2)
        AND occurred_at >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
        AND occurred_at < addDays(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai'), 2)
        AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id)
    UNION ALL
    SELECT batch_id, assumeNotNull(trace_id), occurred_at, occurred_at, 'HTTP', toString(event_phase), agent_id, 0
    FROM LQ13_DataGovernance.interface_monitor_batch_event_all_v2 FINAL
    WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai'))
            AND addDays(toDate(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')), 2)
        AND occurred_at >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
        AND occurred_at < addDays(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai'), 2)
        AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id)
)
GROUP BY batch_id, trace_id
HAVING countIf(is_root_start) > 0
    AND minIf(node_start, is_root_start) >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
    AND minIf(node_start, is_root_start) < toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')
    AND uniqExactIf(agent_id, notEmpty(agent_id)) > 1
ORDER BY root_started_at DESC, batch_id, trace_id
LIMIT 1000;

-- 4. 普通批次列表专项：内部埋点有专家，但批量 HTTP START/FINISH 没有专家。
SELECT batch_id, trace_id, toString(minIf(occurred_at, is_batch_start)) AS batch_started_at,
    arrayStringConcat(arraySort(groupUniqArrayIf(agent_id, notEmpty(agent_id))), ',') AS all_expert_ids,
    arrayStringConcat(arraySort(groupUniqArrayIf(concat(event_scope, '/', event_phase),
        notEmpty(agent_id))), ',') AS expert_locations
FROM
(
    SELECT batch_id, ifNull(trace_id, '') AS trace_id, occurred_at, toString(metric_scope) AS event_scope,
        toString(event_phase) AS event_phase, agent_id, 0 AS is_batch_start, 0 AS is_http_candidate
    FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
    WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai'))
            AND addDays(toDate(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')), 2)
        AND occurred_at >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
        AND occurred_at < addDays(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai'), 2) AND notEmpty(batch_id)
    UNION ALL
    SELECT batch_id, ifNull(trace_id, ''), occurred_at, 'HTTP', toString(event_phase), agent_id,
        event_phase = 'START', event_phase IN ('START', 'FINISH')
    FROM LQ13_DataGovernance.interface_monitor_batch_event_all_v2 FINAL
    WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai'))
            AND addDays(toDate(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')), 2)
        AND occurred_at >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
        AND occurred_at < addDays(toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai'), 2) AND notEmpty(batch_id)
)
GROUP BY batch_id, trace_id
HAVING countIf(is_batch_start) > 0
    AND minIf(occurred_at, is_batch_start) >= toDateTime64('2026-12-17 00:00:00.000', 3, 'Asia/Shanghai')
    AND minIf(occurred_at, is_batch_start) < toDateTime64('2026-12-18 00:00:00.000', 3, 'Asia/Shanghai')
    AND countIf(notEmpty(agent_id)) > 0
    AND countIf(notEmpty(agent_id) AND is_http_candidate) = 0
ORDER BY batch_started_at DESC, batch_id, trace_id
LIMIT 1000;

-- 5. 指定批次查看埋点。候选标记只判断节点类型及父子关系，不代表实际选中；需核对非空 agent_id 和入口标识。
-- 两处批次 ID 和链路 ID 都要替换；不知道链路 ID 时删除两行 AND trace_id = ...。
SELECT source_table, event_id, batch_id, trace_id, toString(occurred_at) AS occurred_at,
    event_scope, event_phase, attempt_id, parent_attempt_id, agent_id,
    current_attribution_candidate,
    multiIf(current_attribution_candidate, 'CURRENT_CANDIDATE',
        event_scope = 'EXECUTION', 'EXCLUDED_EXECUTION',
        event_scope = 'UPSTREAM', 'EXCLUDED_UPSTREAM',
        event_scope IN ('WORKFLOW', 'SERVICE') AND notEmpty(parent_attempt_id), 'EXCLUDED_CHILD_NODE',
        source_table = 'interface_monitor_batch_event_all_v2', 'EXCLUDED_HTTP_NON_START_FINISH',
        'EXCLUDED_OTHER') AS current_rule_result
FROM
(
    SELECT 'interface_monitor_event_all_v2' AS source_table, event_id, batch_id, ifNull(trace_id, '') AS trace_id,
        occurred_at, toString(metric_scope) AS event_scope, toString(event_phase) AS event_phase,
        ifNull(if(metric_scope = 'EXECUTION', nullIf(execution_id, ''), attempt_id), '') AS attempt_id,
        ifNull(parent_attempt_id, '') AS parent_attempt_id, agent_id,
        metric_scope IN ('WORKFLOW', 'SERVICE') AND upper(task_type) != 'MODULE' AND empty(ifNull(parent_attempt_id, ''))
            AS current_attribution_candidate
    FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
    WHERE batch_id = '替换为批次ID'
        AND trace_id = '替换为链路ID'
    UNION ALL
    SELECT 'interface_monitor_batch_event_all_v2', event_id, batch_id, ifNull(trace_id, ''), occurred_at,
        'HTTP', toString(event_phase), ifNull(attempt_id, ''), ifNull(parent_attempt_id, ''), agent_id,
        event_phase IN ('START', 'FINISH')
    FROM LQ13_DataGovernance.interface_monitor_batch_event_all_v2 FINAL
    WHERE batch_id = '替换为批次ID'
        AND trace_id = '替换为链路ID'
)
ORDER BY occurred_at, event_id;
