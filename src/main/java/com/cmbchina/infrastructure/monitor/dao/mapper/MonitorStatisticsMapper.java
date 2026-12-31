package com.cmbchina.infrastructure.monitor.dao.mapper;

import com.cmbchina.domain.monitor.model.MonitorFilter;
import com.cmbchina.domain.monitor.model.MonitorBatchMetric;
import com.cmbchina.domain.monitor.model.MonitorRange;
import com.cmbchina.infrastructure.monitor.dao.po.MonitorCoverageRow;
import com.cmbchina.infrastructure.monitor.dao.po.MonitorStatisticsRow;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 通过独立的 ClickHouse 会话读取接口监控统计。 */
public interface MonitorStatisticsMapper {
    List<MonitorStatisticsRow> queryStatistics(@Param("filter") MonitorFilter filter, @Param("shards") List<String> shards);

    /** 获取批量请求的汇总或分钟指标。 */
    List<MonitorBatchMetric> queryBatchStatistics(@Param("filter") MonitorFilter filter, @Param("shards") List<String> shards);

    List<MonitorCoverageRow> queryCoverage(@Param("range") MonitorRange range, @Param("shards") List<String> shards);
}
