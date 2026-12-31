package com.cmbchina.infrastructure.monitor.dao.config;

import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.cmbchina.infrastructure.monitor.dao.mapper.RuntimeRefreshMapper;
import com.cmbchina.infrastructure.monitor.dao.po.RuntimeShard;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 刷新和分钟覆盖查询使用同一套集群分片标识。 */
@Component
@ConditionalOnProperty(name = "app.monitor.mock-enabled", havingValue = "false", matchIfMissing = true)
public class RuntimeCluster {
    @Value("${app.monitor.clickhouse-cluster:}")
    private String cluster;
    @Autowired
    private RuntimeRefreshMapper discovery;
    @Autowired
    private MonitorClickHouseConfiguration configuration;

    /** 每次请求读取集群拓扑，副本不重复计入分片。 */
    public List<RuntimeShard> discover() {
        if (!StringUtils.hasText(cluster)) {
            throw new BusinessException(ResponseEnum.BUSINESS_ERROR.getCode(), "未配置监控集群名称", null);
        }
        List<RuntimeShard> shards = discovery.shards(cluster);
        if (shards.isEmpty()) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "未找到监控集群分片", null);
        }
        return shards;
    }

    /** 在领取写入权之前确认 HTTP 地址确实直达目标分片的第一副本。 */
    public RuntimeRefreshMapper connect(RuntimeShard shard) {
        RuntimeRefreshMapper mapper = configuration.shardMapper(shard.getHostName());
        if (mapper.localShard(cluster) != shard.getShardNum()) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "监控分片与目标副本不匹配", null);
        }
        return mapper;
    }
}
