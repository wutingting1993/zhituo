-- 本机 ClickHouse 22.3。部署到其他集群时使用实际集群名及复制表引擎。
CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_batch_event
(
    event_id String COMMENT '阶段事件标识，传输重发沿用',
    schema_version UInt16 COMMENT '事件契约版本',
    batch_id String COMMENT '批量请求标识',
    occurred_at DateTime64(3, 'Asia/Shanghai') COMMENT '阶段发生时间',
    occurred_date Date MATERIALIZED toDate(occurred_at) COMMENT '事件日期，北京时间',
    entrypoint String COMMENT '批量查询入口路径',
    agent_id String COMMENT '专家标识，空字符串表示未归属',
    event_phase String COMMENT 'START 或 FINISH',
    outcome String COMMENT 'SUCCESS、PARTIAL_FAILURE、FAILURE 或 CANCELLED',
    elapsed_millis Nullable(UInt64) COMMENT '由 latency_scope 标识计时边界的批次耗时',
    trace_id Nullable(String) COMMENT 'OpenTracing 跟踪标识',
    agent_version Nullable(String) COMMENT '批量请求接收时使用的专家版本',
    latency_scope LowCardinality(String) DEFAULT '' COMMENT 'HTTP 为服务端 HTTP 总耗时，空为旧采集口径',
    business_outcome Nullable(String) COMMENT '批量业务结果',
    http_status Nullable(UInt16) COMMENT '容器观察到的 HTTP 状态码',
    write_outcome Nullable(String) COMMENT 'HTTP 写出结果',
    error_code Nullable(String) COMMENT '已知错误码',
    error_message Nullable(String) COMMENT '脱敏错误摘要'
)
ENGINE = ReplacingMergeTree
PARTITION BY occurred_date
ORDER BY (occurred_date, event_id)
COMMENT '批量入口完整请求周期的阶段事件';

CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_rule_event
(
    event_id String COMMENT '重发时沿用的事件标识',
    occurred_at DateTime64(3, 'Asia/Shanghai') COMMENT '事件发生时间',
    occurred_date Date MATERIALIZED toDate(occurred_at) COMMENT '按北京时间派生的分区日期',
    batch_id String COMMENT '所属批次标识',
    event_type LowCardinality(String) COMMENT '规则终态或执行关联',
    query_index UInt32 COMMENT '规则项在本批请求中的下标',
    rule_id String COMMENT '规则标识',
    interface_id Nullable(String) COMMENT '关联执行使用的配置接口',
    execution_id Nullable(String) COMMENT '共享接口执行标识',
    outcome Nullable(String) COMMENT '规则业务结果',
    error_code Nullable(String) COMMENT '已知错误码',
    error_message Nullable(String) COMMENT '脱敏错误摘要'
)
ENGINE = ReplacingMergeTree
PARTITION BY occurred_date
ORDER BY (batch_id, occurred_at, event_id)
COMMENT '请求链路的规则执行结果和接口关联';

CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_rule_event_all
AS LQ13_DataGovernance.interface_monitor_rule_event
ENGINE = Distributed('local_monitor', 'LQ13_DataGovernance', 'interface_monitor_rule_event', cityHash64(batch_id));

CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_batch_event_all
AS LQ13_DataGovernance.interface_monitor_batch_event
ENGINE = Distributed('local_monitor', 'LQ13_DataGovernance', 'interface_monitor_batch_event', rand())
COMMENT '批量入口完整请求周期的阶段事件分布式查询表';

CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_batch_minute
(
    stat_date Date COMMENT '统计日期，北京时间',
    bucket_start DateTime64(3, 'Asia/Shanghai') COMMENT '自然分钟起点',
    row_kind String COMMENT 'METRIC 指标行或 COVERAGE 已发布覆盖',
    statistics_completed_at Nullable(DateTime64(3, 'Asia/Shanghai')) COMMENT '分钟统计发布时间',
    entrypoint String COMMENT '批量入口，覆盖记录为空',
    agent_id String COMMENT '专家标识，空字符串表示未归属',
    started_count UInt64 COMMENT '接收到的请求数',
    success_count UInt64 COMMENT '全部查询项成功的完成请求数',
    partial_failure_count UInt64 COMMENT '部分查询项失败的完成请求数',
    failure_count UInt64 COMMENT '全部查询项失败或请求异常数',
    cancelled_count UInt64 COMMENT '取消请求数，不计入完成 TPS',
    latency_sum_millis UInt64 COMMENT '成功、部分失败和失败请求的总耗时',
    latency_sample_count UInt64 COMMENT '耗时样本数，不包含取消',
    latency_state AggregateFunction(quantilesTDigestIf(0.95, 0.99), UInt64, UInt8) COMMENT '可合并的整批耗时分布',
    http_latency_only UInt8 DEFAULT 0 COMMENT '耗时分布是否仅包含 HTTP 样本'
)
ENGINE = ReplacingMergeTree
PARTITION BY stat_date
ORDER BY (stat_date, bucket_start, row_kind, entrypoint, agent_id)
COMMENT '专家批量请求分钟离线指标和覆盖';

CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_batch_minute_all
AS LQ13_DataGovernance.interface_monitor_batch_minute
ENGINE = Distributed('local_monitor', 'LQ13_DataGovernance', 'interface_monitor_batch_minute', rand())
COMMENT '专家批量请求分钟离线指标和覆盖分布式查询表';
