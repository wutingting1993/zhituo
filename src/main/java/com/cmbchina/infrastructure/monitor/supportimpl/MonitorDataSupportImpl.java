package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.domain.monitor.model.MonitorCoverage;
import com.cmbchina.domain.monitor.model.MonitorFilter;
import com.cmbchina.domain.monitor.model.MonitorMetric;
import com.cmbchina.domain.monitor.model.MonitorBatchMetric;
import com.cmbchina.domain.monitor.model.MonitorMetricRow;
import com.cmbchina.domain.monitor.model.MonitorRange;
import com.cmbchina.domain.monitor.model.MonitorRefreshCommand;
import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.cmbchina.domain.monitor.support.MonitorDataSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorNameMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorStatisticsMapper;
import com.cmbchina.infrastructure.monitor.dao.po.MonitorCoverageRow;
import com.cmbchina.infrastructure.monitor.dao.po.MonitorStatisticsRow;
import org.springframework.dao.DataAccessException;
import java.util.stream.Collectors;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 读取 ClickHouse 离线统计，并从合并后的业务库补齐名称。 */
@Component
@Slf4j
@ConditionalOnProperty(name = "app.monitor.mock-enabled", havingValue = "false", matchIfMissing = true)
public class MonitorDataSupportImpl implements MonitorDataSupport {
    private static final int BUCKET_MINUTES = 10;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private final ThreadPoolExecutor refreshExecutor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(1),
            task -> new Thread(task, "monitor-refresh"));

    @Autowired
    private MonitorNameMapper nameMapper;

    @Autowired
    private MonitorStatisticsMapper statisticsMapper;

    /** 查询平铺统计结果。 */
    @Override
    public List<MonitorMetricRow> queryStatistics(MonitorFilter request) {
        try {
            List<MonitorStatisticsRow> rows = statisticsMapper.queryStatistics(request);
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
            List<MonitorBatchMetric> metrics = statisticsMapper.queryBatchStatistics(request);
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
            return statisticsMapper.queryCoverage(request).stream().map(this::coverageRow).collect(Collectors.toList());
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "ClickHouse 监控覆盖查询失败", error);
        }
    }

    private MonitorCoverage coverageRow(MonitorCoverageRow row) {
        return MonitorCoverage.builder().availableFrom(toApiTime(row.getAvailableFrom())).availableThrough(toApiTime(row.getAvailableThrough()))
                .effectiveSeconds(row.getEffectiveSeconds()).statisticsCompletedAt(toApiTime(row.getStatisticsCompletedAt())).build();
    }

    /** 固定任务提交时的统计范围，再交给单线程重算。 */
    @Override
    public void refresh(MonitorRefreshCommand request) {
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        long offset = request.getOffset();
        LocalDateTime minuteCutoff = now.truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime cutoff = minuteCutoff.minusMinutes(now.getMinute() % BUCKET_MINUTES);
        boolean hourly = "hour".equals(request.getPeriodType());
        LocalDateTime hourlyMetricFrom = cutoff.minusHours(hourly ? request.getHours() : 0);
        LocalDate start;
        LocalDate end;
        if (hourly) {
            start = hourlyMetricFrom.toLocalDate();
            end = today.plusDays(1);
        } else if ("week".equals(request.getPeriodType())) {
            start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(offset);
            end = start.plusWeeks(1);
        } else if ("month".equals(request.getPeriodType())) {
            start = today.withDayOfMonth(1).minusMonths(offset);
            end = start.plusMonths(1);
        } else {
            start = today.minusDays(offset);
            end = start.plusDays(1);
        }
        if (start.toEpochDay() < 0) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "离线更新日期超出 ClickHouse 支持范围", null);
        }
        LocalDateTime metricFrom = hourly ? hourlyMetricFrom : start.atStartOfDay();
        LocalDateTime batchFrom = hourly ? minuteCutoff.minusHours(request.getHours()) : start.atStartOfDay();
        submitRefresh(start, end, metricFrom, cutoff, batchFrom, minuteCutoff);
    }

    private void submitRefresh(LocalDate start, LocalDate end, LocalDateTime metricFrom, LocalDateTime cutoff, LocalDateTime batchFrom,
            LocalDateTime minuteCutoff) {
        try {
            refreshExecutor.execute(() -> {
                try {
                    for (LocalDate date = start; date.isBefore(end) && date.atStartOfDay().isBefore(minuteCutoff); date = date.plusDays(1)) {
                        refreshDate(date, metricFrom, cutoff, batchFrom, minuteCutoff);
                    }
                } catch (RuntimeException error) {
                    log.error("ClickHouse 监控离线更新失败，接口统计开始={}，批量统计开始={}，截止={}", metricFrom, batchFrom, minuteCutoff, error);
                }
            });
        } catch (RejectedExecutionException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "离线更新任务繁忙，请稍后重试", error);
        }
    }

    /** 停止接收新任务并清理进程内队列。 */
    @PreDestroy
    public void stopRefreshExecutor() {
        refreshExecutor.shutdownNow();
    }

    private void refreshDate(LocalDate date, LocalDateTime metricFrom, LocalDateTime cutoff, LocalDateTime batchFrom, LocalDateTime minuteCutoff) {
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime nextDay = dayStart.plusDays(1);
        LocalDateTime metricStart = metricFrom.isAfter(dayStart) ? metricFrom : dayStart;
        LocalDateTime metricEnd = nextDay.isBefore(cutoff) ? nextDay : cutoff;
        LocalDateTime batchStart = batchFrom.isAfter(dayStart) ? batchFrom : dayStart;
        LocalDateTime batchEnd = nextDay.isBefore(minuteCutoff) ? nextDay : minuteCutoff;
        String statDate = date.toString();
        if (metricStart.isBefore(metricEnd)) {
            String coveredFrom = TIME.format(metricStart);
            String coveredUntil = TIME.format(metricEnd);
            statisticsMapper.saveMetrics(statDate, coveredFrom, coveredUntil, TIME.format(LocalDateTime.now()));
            statisticsMapper.saveCoverage(statDate, coveredFrom, coveredUntil, TIME.format(LocalDateTime.now()));
        }
        if (batchStart.isBefore(batchEnd)) {
            String coveredFrom = TIME.format(batchStart);
            String coveredUntil = TIME.format(batchEnd);
            statisticsMapper.saveBatchMetrics(statDate, coveredFrom, coveredUntil, TIME.format(LocalDateTime.now()));
            statisticsMapper.saveBatchCoverage(statDate, coveredFrom, coveredUntil, TIME.format(LocalDateTime.now()));
        }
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

    /** 从当前数据源批量读取名称。 */
    @Override
    public Map<String, NamedId> names(String group, Set<String> ids) {
        return nameMapper.findNames("interface".equals(group), ids);
    }
}
