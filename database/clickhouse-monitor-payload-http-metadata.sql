-- ClickHouse 22.3.2.1。先在所有节点更新本地表，再更新分布式表。
ALTER TABLE LQ13_DataGovernance.interface_monitor_payload
    ADD COLUMN IF NOT EXISTS request_url Nullable(String) COMMENT '请求方向的实际 URL，包含查询串',
    ADD COLUMN IF NOT EXISTS request_headers Nullable(String) COMMENT '请求方向的多值 HTTP 头部，以 JSON 文本存储',
    ADD COLUMN IF NOT EXISTS response_headers Nullable(String) COMMENT '响应方向的多值 HTTP 头部，以 JSON 文本存储';

ALTER TABLE LQ13_DataGovernance.interface_monitor_payload_all
    ADD COLUMN IF NOT EXISTS request_url Nullable(String) COMMENT '请求方向的实际 URL，包含查询串',
    ADD COLUMN IF NOT EXISTS request_headers Nullable(String) COMMENT '请求方向的多值 HTTP 头部，以 JSON 文本存储',
    ADD COLUMN IF NOT EXISTS response_headers Nullable(String) COMMENT '响应方向的多值 HTTP 头部，以 JSON 文本存储';
