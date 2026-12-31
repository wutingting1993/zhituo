-- 技能运行 / 模块级统计，ClickHouse 22.3。每次单独执行一条 SELECT。
-- 默认上海时间 2026-12-25 全天。全局替换以下两处时间文本即可改为页面请求的 startTime、endTime。
-- 2026-12-25 00:00:00.000（含），2026-12-26 00:00:00.000（不含）。
-- 事件读取延长 10 分钟。若生产覆盖了 TRACE_FINISH_WINDOW_MINUTES，同步替换所有 addMinutes 的分钟数。
-- 先清空页面筛选和模块搜索。先跑 1、2，再按需要执行 3、4。大流量时可先缩短至已知含方案入口的时间段。

-- 1. 工作流分布。先看 module 行，比较原始值和十六进制。每个阶段单独计数。
-- 末尾 20 表示空格。当前 Mapper 对 source 去首尾空格，对 task_type 仅转大写。
-- module_ok_events 是已通过全部行级条件的模块事件数，尚未关联入口。各 missing 列可重叠。
SELECT task_type, hex(task_type) AS type_hex, source, hex(ifNull(source, '')) AS source_hex,
    event_phase, count() AS events, max(occurred_at) AS latest_event,
    countIf(empty(ifNull(trace_id, ''))) AS missing_trace,
    countIf(empty(ifNull(batch_id, ''))) AS missing_batch,
    countIf(empty(trimBoth(ifNull(agent_id, '')))) AS missing_agent,
    countIf(empty(ifNull(sap_id, ''))) AS missing_sap,
    countIf(empty(ifNull(attempt_id, ''))) AS missing_attempt,
    countIf(empty(ifNull(node_id, ''))) AS missing_node,
    countIf(upper(task_type) = 'MODULE' AND trimBoth(ifNull(source, '')) IN ('PROD', '')
        AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id) AND notEmpty(trimBoth(agent_id))
        AND notEmpty(ifNull(sap_id, '')) AND notEmpty(ifNull(attempt_id, ''))
        AND notEmpty(ifNull(node_id, ''))) AS module_ok_events
FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai'))
        AND toDate(addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10))
    AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
    AND occurred_at < addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10)
    AND metric_scope = 'WORKFLOW'
GROUP BY task_type, source, event_phase
ORDER BY events DESC
LIMIT 100;

-- 2. 按完整三字段定位模块在哪一步被过滤。每组只归到首个符合的原因。
-- 这里只统计事件及子任务，不把 START、FINISH 当作两次请求。批量 HTTP 表无 source，不影响入选。
-- 06、07 用于反查有入口却无有效模块的批次。HIT 仅表示观察到带 HIT 的 PLAN 终态。
SELECT reason, count() AS task_keys, sum(mod_events) AS module_events,
    sum(valid_mod) AS valid_module_events, countIf(plan_hit > 0) AS keys_with_plan_hit,
    countIf(plan_miss > 0) AS keys_with_plan_miss, countIf(debug_other > 0) AS keys_with_nonworkflow_debug,
    argMax(trace_id, tuple(latest, trace_id)) AS sample_trace_id,
    hex(argMax(trace_id, tuple(latest, trace_id))) AS sample_trace_hex
FROM
(
    SELECT *, multiIf(
        valid_mod = 0 AND mod_events > 0, '01 模块事件均未通过行级条件',
        valid_mod > 0 AND roots = 0 AND root_events = 0, '02 同三字段没有 LIST 或 PLAN',
        valid_mod > 0 AND roots = 0, '03 有入口事件但未通过正式环境或工号、调用ID检查',
        debug_events > 0, '04 同一子任务含 DEBUG',
        isNull(first_root) OR first_root < toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
            OR first_root >= toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), '05 最早入口开始时间为空或越界',
        valid_mod > 0, '08 可进入模块级统计',
        plan_events > 0, '06 有有效 PLAN 但没有模块事件',
        '07 仅有有效 LIST 入口且没有模块事件') AS reason
    FROM
    (
        SELECT trace_id, agent_id, batch_id, max(occurred_at) AS latest,
            countIf(is_module) AS mod_events,
            countIf(is_module AND eligible AND notEmpty(ifNull(node_id, ''))) AS valid_mod,
            countIf(is_root) AS root_events, countIf(is_root AND eligible) AS roots,
            minIf(toNullable(started_at), is_root AND eligible) AS first_root,
            countIf(is_root AND eligible AND typ = 'PLAN') AS plan_events,
            countIf(is_root AND eligible AND typ = 'PLAN' AND event_phase = 'FINISH' AND cache_result = 'HIT') AS plan_hit,
            countIf(is_root AND eligible AND typ = 'PLAN' AND event_phase = 'FINISH' AND cache_result = 'MISS') AS plan_miss,
            countIf(env = 'DEBUG') AS debug_events,
            countIf(env = 'DEBUG' AND metric_scope != 'WORKFLOW') AS debug_other
        FROM
        (
            SELECT trace_id, agent_id, batch_id, occurred_at, started_at, event_phase, cache_result, node_id, metric_scope,
                upper(task_type) AS typ, trimBoth(ifNull(source, '')) AS env,
                metric_scope = 'WORKFLOW' AND typ = 'MODULE' AS is_module,
                metric_scope = 'WORKFLOW' AND typ IN ('LIST', 'PLAN') AS is_root,
                env IN ('PROD', '') AND notEmpty(ifNull(sap_id, '')) AND notEmpty(ifNull(attempt_id, '')) AS eligible
            FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
            WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai'))
                    AND toDate(addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10))
                AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
                AND occurred_at < addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10)
                AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id) AND notEmpty(trimBoth(agent_id))
                AND (metric_scope = 'WORKFLOW' OR trimBoth(ifNull(source, '')) = 'DEBUG')
        )
        GROUP BY trace_id, agent_id, batch_id
        HAVING mod_events > 0 OR roots > 0
    )
)
GROUP BY reason
ORDER BY reason;

-- 3. 直接执行，自动选一条链路。优先正式模块，再选其他模块、方案、其他工作流。仅取样时对类型去空格。
-- 如要查第 2 条指定样例，把下面从 AND trace_id GLOBAL IN 到对应右括号整段替换为
-- AND trace_id = unhex('这里粘贴完整的 sample_trace_hex')，避免手工复制时丢失空格。
-- 比较同一链路下不同专家、批次及 DEBUG 节点。只有三个键逐项相同才属于同一子任务。
SELECT trace_id, hex(trace_id) AS trace_hex, occurred_at, started_at, metric_scope, task_type, hex(task_type) AS type_hex, event_phase,
    source, hex(ifNull(source, '')) AS source_hex, agent_id, hex(agent_id) AS agent_hex,
    batch_id, hex(batch_id) AS batch_hex, notEmpty(ifNull(sap_id, '')) AS has_sap,
    attempt_id, parent_attempt_id, node_id, cache_result, outcome
FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai'))
        AND toDate(addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10))
    AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
    AND occurred_at < addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10)
    AND trace_id GLOBAL IN
    (
        SELECT argMax(trace_id, tuple(
            multiIf(
                upper(trimBoth(task_type)) = 'MODULE' AND trimBoth(ifNull(source, '')) IN ('PROD', ''), 3,
                upper(trimBoth(task_type)) = 'MODULE', 2,
                upper(trimBoth(task_type)) = 'PLAN', 1, 0),
            occurred_at, trace_id))
        FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
        WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai'))
                AND toDate(addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10))
            AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
            AND occurred_at < addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10)
            AND metric_scope = 'WORKFLOW' AND notEmpty(ifNull(trace_id, ''))
        HAVING count() > 0
    )
    AND (metric_scope = 'WORKFLOW' OR trimBoth(ifNull(source, '')) = 'DEBUG')
ORDER BY occurred_at, event_id
LIMIT 200;

-- 4. 展开 SkillRuntimeMapper.xml 的 MODULE 查询，不带页面筛选。扫描量较大，按需单独运行。
-- 返回的 modules 是模块调用数，category 为完整 node_id。仅展示请求数最高的前 100 项。
SELECT rec.1 AS category, any(rec.2) AS label, count() AS modules, sum(rec.6) AS module_hits,
    sum(rec.7) AS input_tokens,sum(rec.8) AS output_tokens, countIf(rec.9>0) AS token_samples,
    count(rec.5) AS samples
    ,if(count(rec.5)>0,toFloat64(quantileTDigest(0.90)(toUnixTimestamp64Milli(rec.5) - toUnixTimestamp64Milli(rec.4))),NULL) AS p90_ms
    ,if(count(rec.5)>0,toFloat64(quantileTDigest(0.95)(toUnixTimestamp64Milli(rec.5) - toUnixTimestamp64Milli(rec.4))),NULL) AS p95_ms
FROM (
    SELECT trace_id, agent_id, manager AS sap_id, batch_id, kind, branch_id, entry_id, parent_id_final, final_status,
        error_type, req, done, report_hit, mod_count, mod_hits, consumed_in, consumed_out, covered,
        toUnixTimestamp64Milli(done) - toUnixTimestamp64Milli(req) AS ms
        , records
    FROM (
        WITH typ IN ('LIST','PLAN') AS root,
            (typ='LIST' AND empty(ifNull(parent_id,''))) OR
                (typ='PLAN' AND cache_state IN ('HIT','MISS')) AS is_entry,
            typ='MODULE' AS part, cache_state='HIT' AS hit,
            tuple(is_entry,ifNull(stopped,began),attempt_id) AS ordering
        SELECT trace_id, agent_id, batch_id,
            argMaxIf(sap_id,ordering,root) AS manager,
            min(began) AS req, max(stopped) AS done,
            argMaxIf(typ,ordering,root) AS kind, argMaxIf(branch,ordering,root) AS branch_id,
            argMaxIf(attempt_id,ordering,root) AS entry_id,
            argMaxIf(ifNull(parent_id,''),ordering,root) AS parent_id_final,
            argMaxIf(result,ordering,root) AS final_status, argMaxIf(failure,ordering,root) AS error_type,
            kind='PLAN' AND argMaxIf(hit,ordering,root) AS report_hit,
            countIf(part) AS mod_count, countIf(part AND hit) AS mod_hits,
            if(kind='LIST', sumIf(tin,NOT part),sumIf(tin,part)) AS consumed_in,
            if(kind='LIST', sumIf(tout,NOT part),sumIf(tout,part)) AS consumed_out,
            if(kind='LIST',sumIf(coverage,NOT part),sumIf(coverage,part)) AS covered
            ,groupArrayIf(tuple(node_id,title,attempt_id,began,stopped,hit,tin,tout,coverage,result),part) AS records
        FROM (
            SELECT trace_id, agent_id, sap_id, batch_id, attempt_id, node_id, upper(task_type) AS typ,
                argMax(nullIf(node_name,''),event_phase='FINISH') AS title, any(bbk_id) AS branch,
                any(parent_attempt_id) AS parent_id,
                min(started_at) AS began, maxIf(toNullable(occurred_at), event_phase='FINISH') AS stopped,
                argMaxIf(outcome, tuple(occurred_at,event_id), event_phase='FINISH') AS result,
                argMaxIf(cache_result, tuple(occurred_at,event_id), event_phase='FINISH') AS cache_state,
                argMaxIf(if(empty(failure_kind), ifNull(error_code,''), failure_kind),
                    tuple(occurred_at,event_id), event_phase='FINISH') AS failure,
                sumIf(ifNull(tokens,0),event_phase='START') AS tin,
                sumIf(ifNull(tokens,0),event_phase='FINISH') AS tout,
                count(tokens) AS coverage, 0 AS has_debug
            FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
            WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai'))
                    AND toDate(addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10))
                AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
                AND occurred_at < addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10)
                AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id) AND notEmpty(trimBoth(agent_id))
                AND metric_scope='WORKFLOW' AND trimBoth(ifNull(source,'')) IN ('PROD','')
                AND (typ != 'MODULE' OR notEmpty(ifNull(node_id,'')))
                AND notEmpty(ifNull(sap_id,'')) AND notEmpty(ifNull(attempt_id,''))
            GROUP BY trace_id, agent_id, sap_id, batch_id, attempt_id, node_id, typ
            UNION ALL
            SELECT trace_id, agent_id, NULL AS sap_id, batch_id, NULL AS attempt_id, NULL AS node_id,
                '' AS typ, NULL AS title, NULL AS branch, NULL AS parent_id,
                min(start_at) AS began, maxIf(toNullable(occurred_at),event_phase='FINISH') AS stopped,
                '' AS result, '' AS cache_state, '' AS failure, 0 AS tin, 0 AS tout, 0 AS coverage,
                max(is_debug) AS has_debug
            FROM (
                SELECT trace_id, agent_id, batch_id, ifNull(started_at,occurred_at) AS start_at, occurred_at, event_phase,
                    trimBoth(ifNull(source,''))='DEBUG' AS is_debug
                FROM LQ13_DataGovernance.interface_monitor_event_all_v2 FINAL
                WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai'))
                        AND toDate(addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10))
                    AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
                    AND occurred_at < addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10)
                    AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id) AND notEmpty(trimBoth(agent_id))
                    AND ((metric_scope != 'WORKFLOW' AND trimBoth(ifNull(source,'')) IN ('PROD','')) OR is_debug)
                UNION ALL
                SELECT trace_id, agent_id, batch_id, occurred_at AS start_at, occurred_at, event_phase, 0 AS is_debug
                FROM LQ13_DataGovernance.interface_monitor_batch_event_all_v2 FINAL
                WHERE occurred_date BETWEEN toDate(toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai'))
                        AND toDate(addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10))
                    AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
                    AND occurred_at < addMinutes(toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 10)
                    AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id) AND notEmpty(trimBoth(agent_id))
                    AND event_phase IN ('START','FINISH')
            )
            GROUP BY trace_id,agent_id,batch_id
        )
        GROUP BY trace_id,agent_id,batch_id
        HAVING max(has_debug)=0 AND countIf(root)>0 AND minIf(began,root) >= toDateTime64('2026-12-25 00:00:00.000',3,'Asia/Shanghai')
            AND minIf(began,root) < toDateTime64('2026-12-26 00:00:00.000',3,'Asia/Shanghai')
            -- 对照页面请求时按需取消注释并替换值，类型指入口类型。
            -- AND agent_id = '专家ID'
            -- AND manager = '客户经理工号'
            -- AND branch_id = '分行编号'
            -- AND kind = 'PLAN'
            -- AND final_status = 'SUCCESS'
    )
) ARRAY JOIN records AS rec
GROUP BY rec.1
ORDER BY modules DESC,category
LIMIT 100;
