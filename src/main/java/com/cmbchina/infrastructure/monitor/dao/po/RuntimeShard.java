package com.cmbchina.infrastructure.monitor.dao.po;

import lombok.Getter;
import lombok.Setter;

/** 集群中一个分片的固定刷新副本。 */
@Getter
@Setter
public class RuntimeShard {
    private String shardId;
    private int shardNum;
    private String hostName;
}
