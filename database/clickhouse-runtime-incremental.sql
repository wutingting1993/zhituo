-- 每个节点分别执行，替换集群名，先核对原表列定义及复制路径。保留原始表。
CREATE TABLE LQ13_DataGovernance.interface_monitor_event_v2
AS LQ13_DataGovernance.interface_monitor_event
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_event_v2', '{replica}')
PARTITION BY toYYYYMM(occurred_date)
ORDER BY (occurred_date, batch_id, ifNull(attempt_id, ''), event_id)
COMMENT '普通事件';

ALTER TABLE LQ13_DataGovernance.interface_monitor_event_v2
    ADD COLUMN is_entry Nullable(UInt8) DEFAULT NULL COMMENT '工作流入口，历史未标记为空';

CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_event_v2
AS LQ13_DataGovernance.interface_monitor_batch_event
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_batch_event_v2', '{replica}')
PARTITION BY toYYYYMM(occurred_date)
ORDER BY (occurred_date, batch_id, ifNull(attempt_id, ''), event_id)
COMMENT '批量事件';

ALTER TABLE LQ13_DataGovernance.interface_monitor_event_v2 ADD COLUMN ingested_at DateTime64(3, 'Asia/Shanghai') DEFAULT now64(3, 'Asia/Shanghai') COMMENT '首次进入写入链路的上海时间';

CREATE TABLE LQ13_DataGovernance.interface_monitor_event_v2_all
AS LQ13_DataGovernance.interface_monitor_event_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_event_v2',
    cityHash64(if(empty(trimBoth(batch_id)), event_id, batch_id)))
COMMENT '普通事件分布式入口';

ALTER TABLE LQ13_DataGovernance.interface_monitor_batch_event_v2 ADD COLUMN ingested_at DateTime64(3, 'Asia/Shanghai') DEFAULT now64(3, 'Asia/Shanghai') COMMENT '首次进入写入链路的上海时间';

CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_event_v2_all
AS LQ13_DataGovernance.interface_monitor_batch_event_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_batch_event_v2',
    cityHash64(if(empty(trimBoth(batch_id)), event_id, batch_id)))
COMMENT '批量事件分布式入口';
CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_task_detail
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
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_skill_task_detail', '{replica}', version)
PARTITION BY toYYYYMM(anchor_day)
ORDER BY (anchor_day, batch_id, trace_id, agent_id)
COMMENT '技能子任务明细';

CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_task_detail_all
AS LQ13_DataGovernance.interface_monitor_skill_task_detail
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_skill_task_detail', cityHash64(batch_id))
COMMENT '技能子任务明细分布式入口';

CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_module_detail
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
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_skill_module_detail', '{replica}', version)
PARTITION BY toYYYYMM(anchor_day)
ORDER BY (anchor_day, batch_id, trace_id, agent_id, attempt_id)
COMMENT '技能模块执行明细';

CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_module_detail_all
AS LQ13_DataGovernance.interface_monitor_skill_module_detail
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_skill_module_detail', cityHash64(batch_id))
COMMENT '技能模块执行明细分布式入口';

CREATE TABLE LQ13_DataGovernance.interface_monitor_chain_detail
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
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_chain_detail', '{replica}', version)
PARTITION BY toYYYYMM(anchor_day)
ORDER BY (anchor_day, batch_id, trace_id)
COMMENT '技术链路明细';

CREATE TABLE LQ13_DataGovernance.interface_monitor_chain_detail_all
AS LQ13_DataGovernance.interface_monitor_chain_detail
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_chain_detail', cityHash64(batch_id))
COMMENT '技术链路明细分布式入口';
