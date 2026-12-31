-- 慢子任务 / 方案，ClickHouse 22.3，每条 SELECT 单独执行。先跑 1，只有返回空才需要跑 2。
-- 对照页面时清空分行、专家、状态，类型选方案，日期选 2026-12-25。第 1 条只需核对返回行数。
-- 上海时间左闭右开。更改日期须同时替换开始时间、结束时间和事件读取上限（默认结束后 10 分钟）。
-- startTime = 2026-12-25 00:00:00.000
-- endTime = 2026-12-26 00:00:00.000
-- eventsUntil = 2026-12-26 00:10:00.000

-- 1. 当前 SkillRuntimeMapper 的 view=SLOW、taskType=PLAN、page=1，无其他筛选。
-- 保留 cache_result 原始比较逻辑，避免改变入口判定。返回至多 8 条，不设最短耗时。
SELECT trace_id,agent_id,sap_id,batch_id,branch_id AS bbk_id,kind AS task_type,
    final_status AS status,error_type AS reason,entry_id AS attempt,parent_id_final AS parent,
    toString(req) AS started,toString(done) AS ended,toFloat64(ms) AS elapsed_ms,
    report_hit AS hits,mod_count AS modules,mod_hits AS module_hits,
    consumed_in AS input_tokens, consumed_out AS output_tokens, covered>0 AS token_samples
FROM (
    SELECT trace_id, agent_id, manager AS sap_id, batch_id, kind, branch_id, entry_id, parent_id_final, final_status,
        error_type, req, done, report_hit, mod_count, mod_hits, consumed_in, consumed_out, covered,
        toUnixTimestamp64Milli(done) - toUnixTimestamp64Milli(req) AS ms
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
            WHERE occurred_date BETWEEN toDate(substring('2026-12-25 00:00:00.000', 1, 10))
                    AND toDate(substring('2026-12-26 00:10:00.000', 1, 10))
                AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
                AND occurred_at < toDateTime64('2026-12-26 00:10:00.000', 3, 'Asia/Shanghai')
                AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id)
                AND notEmpty(trimBoth(agent_id))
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
                WHERE occurred_date BETWEEN toDate(substring('2026-12-25 00:00:00.000', 1, 10))
                        AND toDate(substring('2026-12-26 00:10:00.000', 1, 10))
                    AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
                    AND occurred_at < toDateTime64('2026-12-26 00:10:00.000', 3, 'Asia/Shanghai')
                    AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id)
                    AND notEmpty(trimBoth(agent_id))
                    AND ((metric_scope != 'WORKFLOW' AND trimBoth(ifNull(source,'')) IN ('PROD','')) OR is_debug)
                UNION ALL
                SELECT trace_id, agent_id, batch_id, occurred_at AS start_at, occurred_at, event_phase, 0 AS is_debug
                FROM LQ13_DataGovernance.interface_monitor_batch_event_all_v2 FINAL
                WHERE occurred_date BETWEEN toDate(substring('2026-12-25 00:00:00.000', 1, 10))
                        AND toDate(substring('2026-12-26 00:10:00.000', 1, 10))
                    AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
                    AND occurred_at < toDateTime64('2026-12-26 00:10:00.000', 3, 'Asia/Shanghai')
                    AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id)
                    AND notEmpty(trimBoth(agent_id))
                    AND event_phase IN ('START','FINISH')
            )
            GROUP BY trace_id,agent_id,batch_id
        )
        GROUP BY trace_id,agent_id,batch_id
        HAVING max(has_debug)=0 AND countIf(root)>0 AND minIf(began,root) >= toDateTime64('2026-12-25 00:00:00.000',3,'Asia/Shanghai')
            AND minIf(began,root) < toDateTime64('2026-12-26 00:00:00.000',3,'Asia/Shanghai')
            AND kind=upper('PLAN')
    )
)
WHERE ms IS NOT NULL ORDER BY ms DESC,trace_id,agent_id,sap_id,batch_id
LIMIT 8;

-- 2. 仅汇总含有效 PLAN 调用的子任务。plan_keys 为总数，其余五列按首次排除原因分类，合计应等于总数。
-- debug_excluded：同一三字段下任一节点为 DEBUG。
-- outside_window：最早有效 LIST/PLAN 入口开始时间为空或越界。
-- picked_list：同一组兼有 LIST、PLAN，最终按入口排序选成 LIST。
-- no_elapsed：选成 PLAN 但整组没有可计算的耗时。
-- eligible_plans：不加页面筛选时可参与慢方案排序的数量，尚未取前 8。
SELECT count() AS plan_keys,
    countIf(stage = 1) AS debug_excluded,
    countIf(stage = 2) AS outside_window,
    countIf(stage = 3) AS picked_list,
    countIf(stage = 4) AS no_elapsed,
    countIf(stage = 5) AS eligible_plans
FROM
(
    SELECT multiIf(
        has_debug_node != 0, 1,
        isNull(first_root) OR first_root < toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
            OR first_root >= toDateTime64('2026-12-26 00:00:00.000', 3, 'Asia/Shanghai'), 2,
        kind != 'PLAN', 3,
        isNull(req) OR isNull(done), 4,
        5) AS stage
    FROM
    (
        WITH typ IN ('LIST','PLAN') AS root,
            (typ='LIST' AND empty(ifNull(parent_id,''))) OR
                (typ='PLAN' AND cache_state IN ('HIT','MISS')) AS is_entry,
            tuple(is_entry,ifNull(stopped,began),attempt_id) AS ordering
        SELECT trace_id, agent_id, batch_id,
            max(has_debug) AS has_debug_node, minIf(began,root) AS first_root,
            argMaxIf(typ,ordering,root) AS kind,
            min(began) AS req, max(stopped) AS done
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
            WHERE occurred_date BETWEEN toDate(substring('2026-12-25 00:00:00.000', 1, 10))
                    AND toDate(substring('2026-12-26 00:10:00.000', 1, 10))
                AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
                AND occurred_at < toDateTime64('2026-12-26 00:10:00.000', 3, 'Asia/Shanghai')
                AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id)
                AND notEmpty(trimBoth(agent_id))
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
                WHERE occurred_date BETWEEN toDate(substring('2026-12-25 00:00:00.000', 1, 10))
                        AND toDate(substring('2026-12-26 00:10:00.000', 1, 10))
                    AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
                    AND occurred_at < toDateTime64('2026-12-26 00:10:00.000', 3, 'Asia/Shanghai')
                    AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id)
                    AND notEmpty(trimBoth(agent_id))
                    AND ((metric_scope != 'WORKFLOW' AND trimBoth(ifNull(source,'')) IN ('PROD','')) OR is_debug)
                UNION ALL
                SELECT trace_id, agent_id, batch_id, occurred_at AS start_at, occurred_at, event_phase, 0 AS is_debug
                FROM LQ13_DataGovernance.interface_monitor_batch_event_all_v2 FINAL
                WHERE occurred_date BETWEEN toDate(substring('2026-12-25 00:00:00.000', 1, 10))
                        AND toDate(substring('2026-12-26 00:10:00.000', 1, 10))
                    AND occurred_at >= toDateTime64('2026-12-25 00:00:00.000', 3, 'Asia/Shanghai')
                    AND occurred_at < toDateTime64('2026-12-26 00:10:00.000', 3, 'Asia/Shanghai')
                    AND notEmpty(ifNull(trace_id, '')) AND notEmpty(batch_id)
                    AND notEmpty(trimBoth(agent_id))
                    AND event_phase IN ('START','FINISH')
            )
            GROUP BY trace_id,agent_id,batch_id
        )
        GROUP BY trace_id,agent_id,batch_id
        HAVING countIf(typ='PLAN') > 0
    )
);
