package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.domain.monitor.model.MonitorCoverage;
import com.cmbchina.domain.monitor.model.MonitorFilter;
import com.cmbchina.domain.monitor.model.MonitorMetric;
import com.cmbchina.domain.monitor.model.MonitorBatchMetric;
import com.cmbchina.domain.monitor.model.MonitorMetricRow;
import com.cmbchina.domain.monitor.model.MonitorRange;
import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.cmbchina.domain.monitor.support.MonitorDataSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.cmbchina.infrastructure.monitor.dao.config.RuntimeCluster;
import com.cmbchina.infrastructure.monitor.dao.po.RuntimeShard;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorNameMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorStatisticsMapper;
import com.cmbchina.infrastructure.monitor.dao.po.MonitorCoverageRow;
import com.cmbchina.infrastructure.monitor.dao.po.MonitorStatisticsRow;
import org.springframework.dao.DataAccessException;
import java.util.stream.Collectors;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 读取 ClickHouse 离线统计，并从合并后的业务库补齐接口名称。 */
@Component
@ConditionalOnProperty(name = "app.monitor.mock-enabled", havingValue = "false", matchIfMissing = true)
public class MonitorDataSupportImpl implements MonitorDataSupport {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    @Autowired
    private MonitorNameMapper nameMapper;

    @Autowired
    private MonitorStatisticsMapper statisticsMapper;
    @Autowired
    private RuntimeCluster cluster;

    /** 查询平铺统计结果。 */
    @Override
    public List<MonitorMetricRow> queryStatistics(MonitorFilter request) {
        try {
            List<MonitorStatisticsRow> rows = statisticsMapper.queryStatistics(request, shards());
            if (rows.stream().anyMatch(MonitorStatisticsRow::isStatisticsConflict)) {
                throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "接口离线统计存在同键冲突，请更新所选日期的统计", null);
            }
            return rows.stream().map(this::metricRow).collect(Collectors.toList());
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "ClickHouse 监控统计查询失败", error);
        }
    }

    /** 查询批量请求的完整周期指标。 */
    @Override
    public List<MonitorBatchMetric> queryBatchStatistics(MonitorFilter request) {
        try {
            List<MonitorBatchMetric> metrics = statisticsMapper.queryBatchStatistics(request, shards());
            if (metrics.stream().anyMatch(MonitorBatchMetric::isStatisticsConflict)) {
                throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "批量分钟统计存在同键冲突，请更新所选日期的统计", null);
            }
            return metrics;
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "ClickHouse 批量请求统计查询失败", error);
        }
    }

    /** 查询离线覆盖结果。 */
    @Override
    public List<MonitorCoverage> queryCoverage(MonitorRange request) {
        try {
            return statisticsMapper.queryCoverage(request, shards()).stream().map(this::coverageRow).collect(Collectors.toList());
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "ClickHouse 监控覆盖查询失败", error);
        }
    }

    private MonitorCoverage coverageRow(MonitorCoverageRow row) {
        return MonitorCoverage.builder().availableFrom(toApiTime(row.getAvailableFrom())).availableThrough(toApiTime(row.getAvailableThrough()))
                .effectiveSeconds(row.getEffectiveSeconds()).statisticsCompletedAt(toApiTime(row.getStatisticsCompletedAt())).build();
    }

    private List<String> shards() {
        return cluster.discover().stream().map(RuntimeShard::getShardId).collect(Collectors.toList());
    }

    /** 将 ClickHouse 协议值转换为领域指标。 */
    private MonitorMetricRow metricRow(MonitorStatisticsRow row) {
        MonitorMetric metric = MonitorMetric.builder().startedCount(row.getStartedCount()).successCount(row.getSuccessCount())
                .failureCount(row.getFailureCount()).timeoutCount(row.getTimeoutCount()).cancelledCount(row.getCancelledCount())
                .cacheReadCount(row.getCacheReadCount()).cacheHitCount(row.getCacheHitCount()).expertCount(row.getExpertCount())
                .interfaceCount(row.getInterfaceCount()).latencySampleCount(row.getLatencySampleCount()).averageQps(row.getAverageQps())
                .successTps(row.getSuccessTps()).activeSecondP95Qps(row.getActiveSecondP95Qps())
                .activeSecondP95SuccessTps(row.getActiveSecondP95SuccessTps()).peakQps(row.getPeakQps()).errorRate(row.getErrorRate())
                .timeoutRate(row.getTimeoutRate()).cacheHitRate(row.getCacheHitRate()).p95Millis(row.getP95Millis()).p99Millis(row.getP99Millis())
                .build();
        return MonitorMetricRow.builder().groupKey(row.getGroupKey()).metricScope(row.getMetricScope()).bucketStart(toApiTime(row.getBucketStart()))
                .bucketEnd(toApiTime(row.getBucketEnd())).effectiveSeconds(row.getEffectiveSeconds()).metric(metric).build();
    }

    /** 将 ClickHouse 返回的日期时间统一为三位毫秒。 */
    private String toApiTime(String value) {
        return value == null ? null : TIME.format(LocalDateTime.parse(value.replace(' ', 'T')));
    }

    /** 查询接口已发布配置中的缓存开关。 */
    @Override
    public Boolean cacheEnabled(String interfaceId) {
        return nameMapper.findCacheEnabled(interfaceId);
    }

    /** 从当前数据源批量读取配置接口名称。 */
    @Override
    public Map<String, NamedId> interfaceNames(Set<String> ids) {
        return nameMapper.findInterfaceNames(ids);
    }
}
