-- 仅用于重建正文表。先停止旧 Flink 正文写入，执行本文件会永久删除已有正文记录。
-- 在所有相关 ClickHouse 节点完成删除后，执行 clickhouse-monitor-payload.sql。
DROP TABLE IF EXISTS LQ13_DataGovernance.interface_monitor_payload_all SYNC;
DROP TABLE IF EXISTS LQ13_DataGovernance.interface_monitor_payload SYNC;
