-- ClickHouse 22.3.2.1。替换 __MONITOR_CLUSTER__，暂停写入并确认分布式表无待发送数据后执行。
ALTER TABLE LQ13_DataGovernance.interface_monitor_payload
    ADD CONSTRAINT IF NOT EXISTS payload_byte_count CHECK body_status != 'CAPTURED' OR ifNull(length(body) = byte_count, 0);

ALTER TABLE LQ13_DataGovernance.interface_monitor_payload DROP CONSTRAINT IF EXISTS payload_integrity;
ALTER TABLE LQ13_DataGovernance.interface_monitor_payload DROP COLUMN IF EXISTS sha256;

-- Distributed 不支持 ALTER CONSTRAINT，仅重建查询表，正文保留在本地表。
DROP TABLE IF EXISTS LQ13_DataGovernance.interface_monitor_payload_all SYNC;
CREATE TABLE IF NOT EXISTS LQ13_DataGovernance.interface_monitor_payload_all
AS LQ13_DataGovernance.interface_monitor_payload
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_payload', cityHash64(batch_id));
