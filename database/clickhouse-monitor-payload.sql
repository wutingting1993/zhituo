-- ClickHouse 22.3.2.1。生产部署前将 __MONITOR_CLUSTER__ 替换为实际集群名。
CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_payload
(
    batch_date Date COMMENT '批次开始日期，按北京时间取日，跨日正文仍归入此日',
    batch_id String COMMENT '链路批次 ID',
    trace_id Nullable(String) COMMENT '批次跟踪 ID，无跟踪上下文时为空',
    node_kind LowCardinality(String) COMMENT 'HTTP 批量请求或 DOWNSTREAM 下游请求（历史 UPSTREAM 兼容）',
    node_id String COMMENT '批量入口路径或下游配置接口 ID',
    attempt_id String COMMENT 'HTTP 取批次 ID，DOWNSTREAM 取实际尝试 ID',
    execution_id Nullable(String) COMMENT '下游请求所属的接口执行 ID',
    direction LowCardinality(String) COMMENT 'REQUEST 请求或 RESPONSE 响应',
    occurred_at DateTime64(3, 'Asia/Shanghai') COMMENT '正文采集时间',
    body Nullable(String) COMMENT '完整 UTF-8 正文文本，空正文为空字符串，正文不可用时为 NULL',
    body_status LowCardinality(String) COMMENT '正文采集和完整性状态',
    content_type Nullable(String) COMMENT '正文媒体类型及字符编码',
    byte_count Nullable(UInt64) COMMENT '有正文时为 UTF-8 文本的字节数，正文不可用时保留已知的原始字节数',
    request_url Nullable(String) COMMENT '请求方向的实际 URL，包含查询串',
    request_headers Nullable(String) COMMENT '请求方向的多值 HTTP 头部，以 JSON 文本存储',
    response_headers Nullable(String) COMMENT '响应方向的多值 HTTP 头部，以 JSON 文本存储',
    CONSTRAINT payload_byte_count CHECK body_status != 'CAPTURED' OR ifNull(length(body) = byte_count, 0)
)
ENGINE = ReplicatedReplacingMergeTree()
PARTITION BY batch_date
ORDER BY (batch_id, node_kind, attempt_id, direction)
COMMENT '批量 HTTP 请求和下游调用的正文快照';

CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_payload_all
AS LQ13_DataGovernance.interface_monitor_payload
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_payload', cityHash64(batch_id));
