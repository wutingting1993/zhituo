package com.cmbchina.domain.monitor.support;

import com.cmbchina.domain.monitor.model.ChainAggregate;
import java.util.List;

/** 按请求入口范围读取分组统计。 */
public interface ChainStatisticsSupport {
    List<ChainAggregate> aggregate(String startTime, String endTime, String expertId);
}
