-- 在报表业务库执行。切点使用上海时间，首次刷新自动按集群拓扑初始化空分片。
CREATE TABLE monitor_runtime_refresh_v2 (
    shard_id varchar(64) NOT NULL COMMENT '固定执行分片标识',
    through_time datetime(3) NOT NULL COMMENT '已完成的入库时间右界，上海时间',
    version bigint NOT NULL DEFAULT 0 COMMENT '已分配的单调重算版本',
    running tinyint NOT NULL DEFAULT 0 COMMENT '已取得写入权，异常接管须先确认旧写入停止',
    PRIMARY KEY (shard_id)
) COMMENT '技能明细增量检查点';
-- 分片一的标识为集群名，其他分片为 集群名:分片编号。已有结果时必须保留原进度和版本。
