-- 每个节点分别执行，替换集群名，先核对原表列定义及复制路径。保留原始表。
CREATE TABLE LQ13_DataGovernance.interface_monitor_event_v2
(
    event_id String COMMENT '阶段事件标识',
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
    error_message Nullable(String) COMMENT '脱敏错误摘要',
    schema_version UInt16 DEFAULT 0 COMMENT '事件契约版本，旧记录缺失时为 0',
    bbk_id Nullable(String) COMMENT '调用分行标识',
    source String DEFAULT 'OTHER' COMMENT '生效的调用来源，旧记录缺失时为 OTHER',
    started_at DateTime64(3, 'Asia/Shanghai') DEFAULT if(event_phase = 'START', occurred_at, fromUnixTimestamp64Milli(toUnixTimestamp64Milli(occurred_at) - toInt64(ifNull(elapsed_millis, 0)), 'Asia/Shanghai')) COMMENT '本次执行或尝试的开始时间，旧终态无该字段时按事件时间和已知耗时估算',
    node_id Nullable(String) COMMENT '工作流定义 ID 或稳定的服务操作标识',
    node_name Nullable(String) COMMENT '执行时的工作流名称或服务操作名称',
    parent_attempt_id Nullable(String) COMMENT '直接父节点的执行标识，入口或旧记录为空',
    sap_id Nullable(String) COMMENT '调用人一事通ID',
    task_type LowCardinality(String) DEFAULT '' COMMENT '名单 LIST 或方案 PLAN',
    tokens Nullable(UInt64) COMMENT 'START 输入或 FINISH 输出 Token',
    is_entry Nullable(UInt8) DEFAULT NULL COMMENT '工作流入口，历史未标记为空',
    ingested_at DateTime64(3, 'Asia/Shanghai') DEFAULT now64(3, 'Asia/Shanghai') COMMENT '首次进入写入链路的上海时间'
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_event_v2', '{replica}')
PARTITION BY toYYYYMM(occurred_date)
ORDER BY (occurred_date, batch_id, ifNull(attempt_id, ''), event_id)
COMMENT '普通事件';

CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_event_v2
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
    elapsed_millis Nullable(UInt64) COMMENT '服务端响应写出完成时的整批耗时毫秒',
    query_count Nullable(UInt32) COMMENT '本批请求查询项数，无法解析时为空',
    trace_id Nullable(String) COMMENT 'OpenTracing 跟踪标识',
    agent_version Nullable(String) COMMENT '批量请求接收时使用的专家版本',
    latency_scope LowCardinality(String) DEFAULT '' COMMENT 'HTTP 为服务端 HTTP 总耗时，空为旧采集口径',
    business_outcome Nullable(String) COMMENT '批量业务结果',
    http_status Nullable(UInt16) COMMENT '容器观察到的 HTTP 状态码',
    write_outcome Nullable(String) COMMENT 'HTTP 写出结果',
    error_code Nullable(String) COMMENT '已知错误码',
    error_message Nullable(String) COMMENT '脱敏错误摘要',
    interface_id Nullable(String) COMMENT '规则失败所属接口',
    rule_id Nullable(String) COMMENT '失败规则标识',
    query_index Nullable(UInt32) COMMENT '失败查询项在原请求中的序号，从 1 开始',
    attempt_id Nullable(String) COMMENT '单次批量 HTTP 调用标识，旧记录为空',
    parent_attempt_id Nullable(String) COMMENT '发起本次批量 HTTP 调用的节点执行标识',
    bbk_id Nullable(String) COMMENT '调用分行标识',
    sap_id Nullable(String) COMMENT '调用人一事通ID',
    ingested_at DateTime64(3, 'Asia/Shanghai') DEFAULT now64(3, 'Asia/Shanghai') COMMENT '首次进入写入链路的上海时间'
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_batch_event_v2', '{replica}')
PARTITION BY toYYYYMM(occurred_date)
ORDER BY (occurred_date, batch_id, ifNull(attempt_id, ''), event_id)
COMMENT '批量事件';

CREATE TABLE LQ13_DataGovernance.interface_monitor_event_all_v2
AS LQ13_DataGovernance.interface_monitor_event_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_event_v2',
    cityHash64(if(empty(trimBoth(batch_id)), event_id, batch_id)))
COMMENT '普通事件分布式入口';

CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_event_all_v2
AS LQ13_DataGovernance.interface_monitor_batch_event_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_batch_event_v2',
    cityHash64(if(empty(trimBoth(batch_id)), event_id, batch_id)))
COMMENT '批量事件分布式入口';
CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_task_detail_v2
(
    anchor_day Date COMMENT '首次落表的批次锚点日',
    batch_id String COMMENT '批次编号',
    trace_id String COMMENT '链路编号',
    agent_id String COMMENT '专家编号',
    sap_id Nullable(String) COMMENT '客户经理工号',
    bbk_id Nullable(String) COMMENT '机构编号',
    task_type LowCardinality(String) COMMENT '任务类型',
    entry_attempt_id Nullable(String) COMMENT '入口调用编号',
    parent_attempt_id Nullable(String) COMMENT '入口父调用编号',
    workflow_start DateTime64(3, 'Asia/Shanghai') COMMENT '最早业务工作流开始时间',
    started_at DateTime64(3, 'Asia/Shanghai') COMMENT '执行开始时间',
    ended_at Nullable(DateTime64(3, 'Asia/Shanghai')) COMMENT '执行结束时间',
    elapsed_ms Nullable(Int64) COMMENT '执行耗时毫秒',
    module_total_ms Nullable(UInt64) COMMENT '模块执行区间并集毫秒',
    status Nullable(String) COMMENT '业务结果',
    failure_kind Nullable(String) COMMENT '失败分类原文',
    error_code Nullable(String) COMMENT '错误码',
    report_hit UInt8 COMMENT '整份报告命中缓存',
    module_count UInt64 COMMENT '模块调用数',
    module_hits UInt64 COMMENT '模块缓存命中数',
    input_tokens UInt64 COMMENT '输入令牌数',
    output_tokens UInt64 COMMENT '输出令牌数',
    token_covered UInt8 COMMENT '是否采集令牌',
    is_valid UInt8 COMMENT '最新版本是否有效',
    version UInt64 COMMENT '分片重算版本'
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_skill_task_detail_v2', '{replica}', version)
PARTITION BY toYYYYMM(anchor_day)
ORDER BY (anchor_day, batch_id, trace_id, agent_id)
COMMENT '技能子任务明细';

CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_task_detail_all_v2
AS LQ13_DataGovernance.interface_monitor_skill_task_detail_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_skill_task_detail_v2', cityHash64(batch_id))
COMMENT '技能子任务明细分布式入口';

CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_module_detail_v2
(
    anchor_day Date COMMENT '首次落表的批次锚点日',
    batch_id String COMMENT '批次编号',
    trace_id String COMMENT '链路编号',
    agent_id String COMMENT '专家编号',
    attempt_id String COMMENT '模块调用编号',
    node_id String COMMENT '完整模块编码',
    node_name Nullable(String) COMMENT '模块名称',
    started_at DateTime64(3, 'Asia/Shanghai') COMMENT '执行开始时间',
    ended_at Nullable(DateTime64(3, 'Asia/Shanghai')) COMMENT '执行结束时间',
    elapsed_ms Nullable(Int64) COMMENT '执行耗时毫秒',
    status Nullable(String) COMMENT '业务结果',
    cache_hit UInt8 COMMENT '模块是否命中缓存',
    input_tokens UInt64 COMMENT '输入令牌数',
    output_tokens UInt64 COMMENT '输出令牌数',
    token_covered UInt8 COMMENT '是否采集令牌',
    is_valid UInt8 COMMENT '最新版本是否有效',
    version UInt64 COMMENT '分片重算版本'
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_skill_module_detail_v2', '{replica}', version)
PARTITION BY toYYYYMM(anchor_day)
ORDER BY (anchor_day, batch_id, trace_id, agent_id, attempt_id)
COMMENT '技能模块执行明细';

CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_module_detail_all_v2
AS LQ13_DataGovernance.interface_monitor_skill_module_detail_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_skill_module_detail_v2', cityHash64(batch_id))
COMMENT '技能模块执行明细分布式入口';

CREATE TABLE LQ13_DataGovernance.interface_monitor_chain_detail_v2
(
    anchor_day Date COMMENT '首次落表的批次锚点日',
    batch_id String COMMENT '批次编号',
    trace_id String COMMENT '链路编号',
    agent_id String COMMENT '专家编号',
    root_sap_id String COMMENT '链路客户经理工号',
    root_bbk_id String COMMENT '链路机构编号',
    root_event_id String COMMENT '首事件编号',
    root_attempt_id String COMMENT '首调用编号',
    root_kind LowCardinality(String) COMMENT '入口类型',
    root_start DateTime64(3, 'Asia/Shanghai') COMMENT '链路开始时间',
    root_end Nullable(DateTime64(3, 'Asia/Shanghai')) COMMENT '链路结束时间',
    root_finish_id Nullable(String) COMMENT '末次终态事件编号',
    root_status LowCardinality(String) COMMENT '链路结果',
    root_error_message Nullable(String) COMMENT '最后失败信息',
    elapsed_ms Nullable(Int64) COMMENT '执行耗时毫秒',
    chain_type LowCardinality(String) COMMENT '链路业务类型',
    data_type LowCardinality(String) COMMENT '运行环境',
    interface_ids Array(String) COMMENT '接口编号集合',
    is_valid UInt8 COMMENT '最新版本是否有效',
    version UInt64 COMMENT '分片重算版本'
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_chain_detail_v2', '{replica}', version)
PARTITION BY toYYYYMM(anchor_day)
ORDER BY (anchor_day, batch_id, trace_id)
COMMENT '技术链路明细';

CREATE TABLE LQ13_DataGovernance.interface_monitor_chain_detail_all_v2
AS LQ13_DataGovernance.interface_monitor_chain_detail_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_chain_detail_v2', cityHash64(batch_id))
COMMENT '技术链路明细分布式入口';

CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_call_detail_v2
(
    anchor_day Date COMMENT '批次固定锚点日',
    batch_id String COMMENT '批次编号',
    attempt_id String COMMENT 'HTTP 调用编号，存量缺失为空串',
    agent_id String COMMENT '优先取有专家的最早终态，回退到开始事件',
    phases Array(Tuple(DateTime64(3, 'Asia/Shanghai'), String, String, String, String, String, Nullable(UInt64), Nullable(String), Nullable(String), Nullable(String), Nullable(String)))
        COMMENT '按时间、入口、原专家、事件编号排序的阶段，含阶段、结果、HTTP毫秒、链路编号、专家版本、分行和工号',
    is_valid UInt8 COMMENT '当前版本有效标志',
    version UInt64 COMMENT '分片重算版本'
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_batch_call_detail_v2', '{replica}', version)
PARTITION BY toYYYYMM(anchor_day)
ORDER BY (anchor_day, batch_id, attempt_id)
COMMENT '引擎批量 HTTP 调用明细';

CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_call_detail_all_v2
AS LQ13_DataGovernance.interface_monitor_batch_call_detail_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_batch_call_detail_v2', cityHash64(batch_id))
COMMENT '批量调用明细分布式入口';

CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_minute_v2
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
    http_latency_only UInt8 DEFAULT 0 COMMENT '耗时分布是否仅包含 HTTP 样本',
    shard_id String COMMENT '统计来源分片',
    version UInt64 COMMENT '分片重算版本'
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_batch_minute_v2', '{replica}', version)
PARTITION BY toYYYYMM(stat_date)
ORDER BY (stat_date, bucket_start, row_kind, entrypoint, agent_id, shard_id)
COMMENT '分片批量分钟统计及覆盖';

CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_minute_all_v2
AS LQ13_DataGovernance.interface_monitor_batch_minute_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_batch_minute_v2')
COMMENT '批量分钟只读分布式入口';

CREATE TABLE LQ13_DataGovernance.interface_monitor_payload_v2
(
    batch_date Date COMMENT '批次开始日期，按北京时间取日，跨日正文仍归入此日',
    batch_id String COMMENT '链路批次 ID',
    trace_id Nullable(String) COMMENT '批次跟踪 ID，无跟踪上下文时为空',
    node_kind LowCardinality(String) COMMENT 'HTTP 批量请求或 UPSTREAM 上游尝试',
    node_id String COMMENT '批量入口路径或上游配置接口 ID',
    attempt_id String COMMENT 'HTTP 取批次 ID，UPSTREAM 取实际尝试 ID',
    execution_id Nullable(String) COMMENT '上游尝试所属的接口执行 ID',
    direction LowCardinality(String) COMMENT 'REQUEST 请求或 RESPONSE 响应',
    occurred_at DateTime64(3, 'Asia/Shanghai') COMMENT '正文采集时间',
    body Nullable(String) COMMENT '完整 UTF-8 正文文本，空正文为空字符串，正文不可用时为 NULL',
    body_status LowCardinality(String) COMMENT '正文采集和完整性状态',
    content_type Nullable(String) COMMENT '正文媒体类型及字符编码',
    byte_count Nullable(UInt64) COMMENT '有正文时为 UTF-8 文本的字节数，正文不可用时保留已知的原始字节数',
    request_url Nullable(String) COMMENT '请求方向的实际 URL，包含查询串',
    request_headers Nullable(String) COMMENT '请求方向的多值 HTTP 头部，以 JSON 文本存储',
    response_headers Nullable(String) COMMENT '响应方向的多值 HTTP 头部，以 JSON 文本存储',
    CONSTRAINT payload_byte_count CHECK (body_status != 'CAPTURED') OR ifNull(length(body) = byte_count, 0)
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_payload_v2', '{replica}')
PARTITION BY toYYYYMM(batch_date)
ORDER BY (batch_date, batch_id, node_kind, attempt_id, direction);

CREATE TABLE LQ13_DataGovernance.interface_monitor_payload_all_v2
AS LQ13_DataGovernance.interface_monitor_payload_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_payload_v2', cityHash64(batch_id));

CREATE TABLE LQ13_DataGovernance.interface_monitor_execution_detail_v2
(
    stat_date Date,
    scope String, stage String, missing UInt8, operation_id String,
    occurred_at DateTime64(3, 'Asia/Shanghai'), interface_id String, agent_id String,
    outcome String, failure_kind String, cache_result String, elapsed_millis Nullable(UInt64),
    touched_buckets Array(DateTime('Asia/Shanghai')), version UInt64
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_execution_detail_v2', '{replica}', version)
PARTITION BY toYYYYMM(stat_date)
ORDER BY (stat_date, scope, stage, missing, operation_id);

CREATE TABLE LQ13_DataGovernance.interface_monitor_execution_detail_all_v2
AS LQ13_DataGovernance.interface_monitor_execution_detail_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_execution_detail_v2');

CREATE TABLE LQ13_DataGovernance.interface_monitor_offline_daily_v2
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
    latency_state AggregateFunction(quantilesTDigestIf(0.95, 0.99), UInt64, UInt8) COMMENT '耗时百分位聚合状态',
    second_counts Tuple(Array(UInt16), Array(UInt64), Array(UInt64), Array(UInt64)) COMMENT '活跃秒在桶内的偏移、开始次数、成功完成次数和事件次数',
    shard_id String, version UInt64
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_offline_daily_v2', '{replica}', version)
PARTITION BY toYYYYMM(stat_date)
ORDER BY (stat_date, bucket_start, row_kind, interface_id, agent_id, metric_scope, shard_id);

CREATE TABLE LQ13_DataGovernance.interface_monitor_offline_daily_all_v2
AS LQ13_DataGovernance.interface_monitor_offline_daily_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_offline_daily_v2');
