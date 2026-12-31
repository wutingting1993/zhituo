-- ClickHouse 22.3.2.1。每次从 SELECT 到分号单独执行。
-- 默认排查北京时间 2026-12-28 全天，事件读取延长 10 分钟。
-- 执行前全局替换开始、结束时间；第 2 条还需替换 traceId。
-- 所有可执行语句均为 SELECT，不会修改生产数据。

-- 1. 按工作流定义检查 LIST、PLAN、MODULE 的事件量和关键关联字段完整性。
-- LIST 同时包含名单入口、初筛、精筛等工作流，结合 node_id、node_name 判断实际节点。
SELECT task_type, node_id, any(node_name) AS node_name,
    count() AS event_count,
    uniqExactIf(attempt_id, notEmpty(attempt_id)) AS call_count,
    countIf(event_phase = 'START') AS start_events,
    countIf(event_phase = 'FINISH') AS finish_events,
    countIf(empty(trace_id)) AS missing_trace_events,
    countIf(empty(agent_id)) AS missing_agent_events,
    countIf(empty(batch_id)) AS missing_batch_events,
    countIf(empty(sap_id)) AS missing_sap_events,
    countIf(empty(attempt_id)) AS missing_attempt_events,
    countIf(task_type IN ('PLAN', 'MODULE') AND empty(parent_attempt_id)) AS missing_parent_events,
    countIf(task_type = 'MODULE' AND empty(node_id)) AS missing_module_node_events,
    countIf(source = 'DEBUG') AS debug_events,
    max(occurred_at) AS latest_event_at
FROM
(
    SELECT occurred_at,
        upper(trimBoth(toString(task_type))) AS task_type,
        upper(trimBoth(toString(event_phase))) AS event_phase,
        upper(trimBoth(ifNull(source, ''))) AS source,
        ifNull(trace_id, '') AS trace_id,
        trimBoth(ifNull(agent_id, '')) AS agent_id,
        ifNull(batch_id, '') AS batch_id,
        ifNull(sap_id, '') AS sap_id,
        ifNull(attempt_id, '') AS attempt_id,
        ifNull(parent_attempt_id, '') AS parent_attempt_id,
        ifNull(node_id, '') AS node_id,
        ifNull(node_name, '') AS node_name
    FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
    WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai'))
            AND toDate(addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10))
        AND occurred_at >= toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai')
        AND occurred_at < addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10)
        AND upper(trimBoth(toString(metric_scope))) = 'WORKFLOW'
)
WHERE task_type IN ('LIST', 'PLAN', 'MODULE')
GROUP BY task_type, node_id
ORDER BY task_type, call_count DESC, node_id
LIMIT 1000;

-- 2. 指定 traceId 展开调用级链路。按 parent_attempt_id 找父行即可看到断点。
-- 如同一 traceId 下有多位专家，可取消 agent_id 条件注释后替换专家 ID。
SELECT multiIf(
        task_type = 'LIST' AND empty(parent_attempt_id), '01_LIST_ENTRY',
        task_type = 'LIST', '02_LIST_CHILD',
        task_type = 'PLAN', '03_PLAN',
        task_type = 'MODULE', '04_MODULE',
        '99_OTHER') AS chain_role,
    trace_id, agent_id, sap_id, batch_id, task_type,
    attempt_id, parent_attempt_id, node_id, node_name,
    started_at, finished_at, outcome, cache_result, source,
    start_events, finish_events
FROM
(
    SELECT trace_id, agent_id, batch_id, attempt_id, task_type, node_id,
        argMax(sap_id, tuple(occurred_at, event_id)) AS sap_id,
        argMax(parent_attempt_id, tuple(occurred_at, event_id)) AS parent_attempt_id,
        argMaxIf(node_name, tuple(occurred_at, event_id), notEmpty(node_name)) AS node_name,
        min(started_at) AS started_at,
        maxIf(toNullable(occurred_at), event_phase = 'FINISH') AS finished_at,
        argMaxIf(outcome, tuple(occurred_at, event_id), event_phase = 'FINISH') AS outcome,
        argMaxIf(cache_result, tuple(occurred_at, event_id), event_phase = 'FINISH') AS cache_result,
        groupUniqArray(source) AS source,
        countIf(event_phase = 'START') AS start_events,
        countIf(event_phase = 'FINISH') AS finish_events
    FROM
    (
        SELECT event_id, occurred_at, started_at,
            ifNull(trace_id, '') AS trace_id,
            trimBoth(ifNull(agent_id, '')) AS agent_id,
            ifNull(batch_id, '') AS batch_id,
            ifNull(sap_id, '') AS sap_id,
            ifNull(attempt_id, '') AS attempt_id,
            ifNull(parent_attempt_id, '') AS parent_attempt_id,
            ifNull(node_id, '') AS node_id,
            ifNull(node_name, '') AS node_name,
            upper(trimBoth(toString(task_type))) AS task_type,
            upper(trimBoth(toString(event_phase))) AS event_phase,
            upper(trimBoth(toString(outcome))) AS outcome,
            upper(trimBoth(toString(cache_result))) AS cache_result,
            upper(trimBoth(ifNull(source, ''))) AS source
        FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
        WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai'))
                AND toDate(addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10))
            AND occurred_at >= toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai')
            AND occurred_at < addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10)
            AND upper(trimBoth(toString(metric_scope))) = 'WORKFLOW'
            AND trace_id = '替换为traceId'
            -- AND agent_id = '替换为专家ID'
    )
    WHERE task_type IN ('LIST', 'PLAN', 'MODULE')
    GROUP BY trace_id, agent_id, batch_id, attempt_id, task_type, node_id
)
ORDER BY started_at, chain_role, attempt_id;

-- 3. 校验个人报告入口是否正确关联名单入口。
-- PLAN 在目标日内；LIST 父节点额外向前读取 2 天，避免名单早于报告造成误判。
SELECT multiIf(
        empty(plan_parent_attempt_id), '01_PLAN_PARENT_EMPTY',
        empty(list_attempt_id), '02_LIST_PARENT_NOT_FOUND',
        list_context_count > 1, '03_LIST_ATTEMPT_ID_NOT_UNIQUE',
        plan_trace_id != list_trace_id, '04_TRACE_MISMATCH',
        plan_agent_id != list_agent_id, '05_AGENT_MISMATCH',
        plan_sap_id != list_sap_id, '06_SAP_MISMATCH',
        notEmpty(list_parent_attempt_id), '07_PLAN_POINTS_TO_LIST_CHILD',
        '00_LINK_OK') AS link_status,
    plan_trace_id, plan_agent_id, plan_sap_id, plan_batch_id,
    plan_attempt_id, plan_parent_attempt_id, plan_node_id, plan_started_at,
    list_trace_id, list_agent_id, list_sap_id, list_batch_id,
    list_attempt_id, list_parent_attempt_id, list_node_id, list_started_at,
    list_context_count
FROM
(
    SELECT trace_id AS plan_trace_id,
        agent_id AS plan_agent_id,
        argMax(sap_id, tuple(occurred_at, event_id)) AS plan_sap_id,
        batch_id AS plan_batch_id,
        attempt_id AS plan_attempt_id,
        argMax(parent_attempt_id, tuple(occurred_at, event_id)) AS plan_parent_attempt_id,
        argMax(node_id, tuple(occurred_at, event_id)) AS plan_node_id,
        min(started_at) AS plan_started_at
    FROM
    (
        SELECT event_id, occurred_at, started_at,
            ifNull(trace_id, '') AS trace_id,
            trimBoth(ifNull(agent_id, '')) AS agent_id,
            ifNull(batch_id, '') AS batch_id,
            ifNull(sap_id, '') AS sap_id,
            ifNull(attempt_id, '') AS attempt_id,
            ifNull(parent_attempt_id, '') AS parent_attempt_id,
            ifNull(node_id, '') AS node_id
        FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
        WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai'))
                AND toDate(addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10))
            AND occurred_at >= toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai')
            AND occurred_at < addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10)
            AND upper(trimBoth(toString(metric_scope))) = 'WORKFLOW'
            AND upper(trimBoth(toString(task_type))) = 'PLAN'
    )
    GROUP BY trace_id, agent_id, batch_id, attempt_id
) AS plan_calls
GLOBAL ANY LEFT JOIN
(
    SELECT attempt_id AS list_attempt_id,
        argMax(trace_id, tuple(occurred_at, event_id)) AS list_trace_id,
        argMax(agent_id, tuple(occurred_at, event_id)) AS list_agent_id,
        argMax(sap_id, tuple(occurred_at, event_id)) AS list_sap_id,
        argMax(batch_id, tuple(occurred_at, event_id)) AS list_batch_id,
        argMax(parent_attempt_id, tuple(occurred_at, event_id)) AS list_parent_attempt_id,
        argMax(node_id, tuple(occurred_at, event_id)) AS list_node_id,
        min(started_at) AS list_started_at,
        uniqExact(tuple(trace_id, agent_id, batch_id)) AS list_context_count
    FROM
    (
        SELECT event_id, occurred_at, started_at,
            ifNull(trace_id, '') AS trace_id,
            trimBoth(ifNull(agent_id, '')) AS agent_id,
            ifNull(batch_id, '') AS batch_id,
            ifNull(sap_id, '') AS sap_id,
            ifNull(attempt_id, '') AS attempt_id,
            ifNull(parent_attempt_id, '') AS parent_attempt_id,
            ifNull(node_id, '') AS node_id
        FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
        WHERE occurred_date BETWEEN addDays(toDate(toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai')), -2)
                AND toDate(addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10))
            AND occurred_at >= addDays(toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai'), -2)
            AND occurred_at < addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10)
            AND upper(trimBoth(toString(metric_scope))) = 'WORKFLOW'
            AND upper(trimBoth(toString(task_type))) = 'LIST'
            AND notEmpty(ifNull(attempt_id, ''))
    )
    GROUP BY attempt_id
) AS list_calls
ON plan_calls.plan_parent_attempt_id = list_calls.list_attempt_id
ORDER BY link_status DESC, plan_started_at DESC, plan_trace_id, plan_attempt_id
LIMIT 1000;

-- 4. 校验模块是否关联同一份个人报告中的 PLAN 调用。
SELECT multiIf(
        empty(module_parent_attempt_id), '01_MODULE_PARENT_EMPTY',
        empty(plan_attempt_id), '02_PLAN_PARENT_NOT_FOUND',
        plan_context_count > 1, '03_PLAN_ATTEMPT_ID_NOT_UNIQUE',
        module_trace_id != plan_trace_id, '04_TRACE_MISMATCH',
        module_agent_id != plan_agent_id, '05_AGENT_MISMATCH',
        module_batch_id != plan_batch_id, '06_BATCH_MISMATCH',
        module_sap_id != plan_sap_id, '07_SAP_MISMATCH',
        '00_LINK_OK') AS link_status,
    module_trace_id, module_agent_id, module_sap_id, module_batch_id,
    module_attempt_id, module_parent_attempt_id, module_node_id, module_started_at,
    plan_trace_id, plan_agent_id, plan_sap_id, plan_batch_id,
    plan_attempt_id, plan_node_id, plan_started_at,
    plan_context_count
FROM
(
    SELECT trace_id AS module_trace_id,
        agent_id AS module_agent_id,
        argMax(sap_id, tuple(occurred_at, event_id)) AS module_sap_id,
        batch_id AS module_batch_id,
        attempt_id AS module_attempt_id,
        argMax(parent_attempt_id, tuple(occurred_at, event_id)) AS module_parent_attempt_id,
        argMax(node_id, tuple(occurred_at, event_id)) AS module_node_id,
        min(started_at) AS module_started_at
    FROM
    (
        SELECT event_id, occurred_at, started_at,
            ifNull(trace_id, '') AS trace_id,
            trimBoth(ifNull(agent_id, '')) AS agent_id,
            ifNull(batch_id, '') AS batch_id,
            ifNull(sap_id, '') AS sap_id,
            ifNull(attempt_id, '') AS attempt_id,
            ifNull(parent_attempt_id, '') AS parent_attempt_id,
            ifNull(node_id, '') AS node_id
        FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
        WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai'))
                AND toDate(addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10))
            AND occurred_at >= toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai')
            AND occurred_at < addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10)
            AND upper(trimBoth(toString(metric_scope))) = 'WORKFLOW'
            AND upper(trimBoth(toString(task_type))) = 'MODULE'
    )
    GROUP BY trace_id, agent_id, batch_id, attempt_id
) AS module_calls
GLOBAL ANY LEFT JOIN
(
    SELECT attempt_id AS plan_attempt_id,
        argMax(trace_id, tuple(occurred_at, event_id)) AS plan_trace_id,
        argMax(agent_id, tuple(occurred_at, event_id)) AS plan_agent_id,
        argMax(sap_id, tuple(occurred_at, event_id)) AS plan_sap_id,
        argMax(batch_id, tuple(occurred_at, event_id)) AS plan_batch_id,
        argMax(node_id, tuple(occurred_at, event_id)) AS plan_node_id,
        min(started_at) AS plan_started_at,
        uniqExact(tuple(trace_id, agent_id, batch_id)) AS plan_context_count
    FROM
    (
        SELECT event_id, occurred_at, started_at,
            ifNull(trace_id, '') AS trace_id,
            trimBoth(ifNull(agent_id, '')) AS agent_id,
            ifNull(batch_id, '') AS batch_id,
            ifNull(sap_id, '') AS sap_id,
            ifNull(attempt_id, '') AS attempt_id,
            ifNull(node_id, '') AS node_id
        FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
        WHERE occurred_date BETWEEN addDays(toDate(toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai')), -2)
                AND toDate(addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10))
            AND occurred_at >= addDays(toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai'), -2)
            AND occurred_at < addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10)
            AND upper(trimBoth(toString(metric_scope))) = 'WORKFLOW'
            AND upper(trimBoth(toString(task_type))) = 'PLAN'
            AND notEmpty(ifNull(attempt_id, ''))
    )
    GROUP BY attempt_id
) AS plan_calls
ON module_calls.module_parent_attempt_id = plan_calls.plan_attempt_id
ORDER BY link_status DESC, module_started_at DESC, module_trace_id, module_attempt_id
LIMIT 1000;

-- 5. 检查 attempt_id 是否在多个业务上下文或任务类型中复用。
-- 有结果时，父子关联即使字段齐全也可能串错，应先修复调用 ID 生成或透传。
SELECT attempt_id,
    uniqExact(tuple(trace_id, agent_id, batch_id)) AS context_count,
    uniqExact(task_type) AS task_type_count,
    groupUniqArray(task_type) AS task_types,
    groupUniqArray(trace_id) AS trace_ids,
    groupUniqArray(agent_id) AS agent_ids,
    groupUniqArray(batch_id) AS batch_ids,
    min(started_at) AS first_started_at,
    max(occurred_at) AS last_event_at,
    count() AS event_count
FROM
(
    SELECT occurred_at, started_at,
        ifNull(trace_id, '') AS trace_id,
        trimBoth(ifNull(agent_id, '')) AS agent_id,
        ifNull(batch_id, '') AS batch_id,
        ifNull(attempt_id, '') AS attempt_id,
        upper(trimBoth(toString(task_type))) AS task_type
    FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
    WHERE occurred_date BETWEEN addDays(toDate(toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai')), -2)
            AND toDate(addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10))
        AND occurred_at >= addDays(toDateTime64('2026-12-28 00:00:00.000', 3, 'Asia/Shanghai'), -2)
        AND occurred_at < addMinutes(toDateTime64('2026-12-29 00:00:00.000', 3, 'Asia/Shanghai'), 10)
        AND upper(trimBoth(toString(metric_scope))) = 'WORKFLOW'
        AND upper(trimBoth(toString(task_type))) IN ('LIST', 'PLAN', 'MODULE')
        AND notEmpty(ifNull(attempt_id, ''))
)
GROUP BY attempt_id
HAVING context_count > 1 OR task_type_count > 1
ORDER BY last_event_at DESC, attempt_id
LIMIT 1000;
