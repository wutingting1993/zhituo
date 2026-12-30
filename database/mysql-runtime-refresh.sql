-- 在报表业务库执行。切点使用上海时间，每个固定执行分片初始化一行。
CREATE TABLE monitor_runtime_refresh (
    shard_id varchar(64) NOT NULL COMMENT '固定执行分片标识',
    through_time datetime(3) NOT NULL COMMENT '已完成的入库时间右界，上海时间',
    version bigint NOT NULL DEFAULT 0 COMMENT '已分配的单调重算版本',
    running tinyint NOT NULL DEFAULT 0 COMMENT '已取得写入权，异常接管须先确认旧写入停止',
    PRIMARY KEY (shard_id)
) COMMENT '技能明细增量检查点';
-- INSERT INTO monitor_runtime_refresh (shard_id,through_time) VALUES ('分片标识','初始化切点');
