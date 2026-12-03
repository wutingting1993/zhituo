-- 仅在本机开发用 ClickHouse 执行。
CREATE DATABASE IF NOT EXISTS LQ13_DataGovernance;

CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_event
(
    event_id String COMMENT '样例事件标识',
    occurred_at DateTime64(3, 'Asia/Shanghai') COMMENT '事件时间',
    occurred_date Date MATERIALIZED toDate(occurred_at) COMMENT '事件日期',
    interface_id String COMMENT '接口标识',
    agent_id String COMMENT '专家标识',
    metric_scope String COMMENT '指标口径',
    event_phase String COMMENT '事件阶段',
    outcome String COMMENT '调用结果',
    failure_kind String COMMENT '失败类型',
    cache_result String COMMENT '缓存读取结果',
    elapsed_millis Nullable(UInt64) COMMENT '调用耗时毫秒',
    batch_id String COMMENT '所属批量查询',
    trace_id Nullable(String) COMMENT 'OpenTracing 跟踪标识',
    execution_id String COMMENT '共享接口执行标识',
    attempt_id Nullable(String) COMMENT '上游尝试标识',
    agent_version Nullable(String) COMMENT '专家版本',
    http_status Nullable(UInt16) COMMENT 'HTTP 状态码',
    error_code Nullable(String) COMMENT '已知错误码',
    error_message Nullable(String) COMMENT '采集的错误信息原文'
)
ENGINE = ReplacingMergeTree
PARTITION BY occurred_date
ORDER BY (occurred_date, event_id);

CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_event_all
AS LQ13_DataGovernance.interface_monitor_event
ENGINE = Distributed('local_monitor', 'LQ13_DataGovernance', 'interface_monitor_event', rand());

CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_offline_daily
(
    stat_date Date COMMENT '统计日期',
    bucket_start DateTime64(3, 'Asia/Shanghai') COMMENT '十分钟桶起始时间',
    row_kind String COMMENT '指标或覆盖记录类型',
    statistics_completed_at Nullable(DateTime64(3, 'Asia/Shanghai')) COMMENT '统计完成时间',
    interface_id String COMMENT '接口标识',
    agent_id String COMMENT '专家标识',
    metric_scope String COMMENT '指标口径',
    started_count UInt64 COMMENT '开始次数',
    success_count UInt64 COMMENT '成功次数',
    failure_count UInt64 COMMENT '失败次数',
    timeout_count UInt64 COMMENT '超时次数',
    cancelled_count UInt64 COMMENT '取消次数',
    cache_read_count UInt64 COMMENT '缓存读取次数',
    cache_hit_count UInt64 COMMENT '缓存命中次数',
    latency_sample_count UInt64 COMMENT '耗时样本数',
    latency_state AggregateFunction(quantilesTDigestIf(0.95, 0.99), UInt64, UInt8) COMMENT '耗时百分位聚合状态'
)
ENGINE = ReplacingMergeTree
PARTITION BY stat_date
ORDER BY (stat_date, bucket_start, row_kind, interface_id, agent_id, metric_scope);

CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_offline_daily_all
AS LQ13_DataGovernance.interface_monitor_offline_daily
ENGINE = Distributed('local_monitor', 'LQ13_DataGovernance', 'interface_monitor_offline_daily', rand());

-- 生成最近七个完整自然日的事件。写入后通过现有 refresh 接口生成统计。
INSERT INTO LQ13_DataGovernance.interface_monitor_event
    (event_id, occurred_at, interface_id, agent_id, metric_scope, event_phase,
     outcome, failure_kind, cache_result, elapsed_millis)
SELECT
    concat(toString(toDate(sample_time)), '-local-', toString(number % 144), '-', toString(phase)),
    sample_time + toIntervalSecond(phase + 1),
    concat('local-iface-', toString(number % 3 + 1)),
    if(number % 5 = 0, '', concat('local-expert-', toString(number % 2 + 1))),
    'EXECUTION',
    if(phase = 0, 'START', 'FINISH'),
    multiIf(phase = 0, '', number % 11 = 0, 'FAILURE', number % 17 = 0, 'CANCELLED', 'SUCCESS'),
    if(phase = 1 AND number % 22 = 0, 'TIMEOUT', ''),
    multiIf(phase = 0, '', number % 3 = 0, 'HIT', 'MISS'),
    if(phase = 0, NULL, toUInt64(40 + number % 900))
FROM
(
    SELECT number,
        addMinutes(
            toDateTime64(addDays(toDate(now('Asia/Shanghai')), -7 + toInt32(intDiv(number, 144))), 3, 'Asia/Shanghai'),
            toInt32(number % 144) * 10
        ) AS sample_time
    FROM numbers(1008)
)
ARRAY JOIN [0, 1] AS phase;
