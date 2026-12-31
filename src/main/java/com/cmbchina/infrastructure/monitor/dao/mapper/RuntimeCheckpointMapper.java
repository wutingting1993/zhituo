package com.cmbchina.infrastructure.monitor.dao.mapper;

import com.cmbchina.infrastructure.monitor.dao.po.RuntimeCheckpoint;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 在业务库中按分片获取写入权，并校验提交版本。 */
@Mapper
public interface RuntimeCheckpointMapper {
    RuntimeCheckpoint load(@Param("shard") String shard);

    void initialize(@Param("shard") String shard, @Param("start") LocalDateTime start);

    int claim(@Param("shard") String shard, @Param("previous") long previous);

    int finish(@Param("shard") String shard, @Param("version") long version, @Param("until") LocalDateTime until);
}
