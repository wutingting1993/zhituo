package com.cmbchina.application.monitor.api;

import com.cmbchina.application.monitor.api.dto.ChainStatisticsRequest;
import com.cmbchina.application.monitor.api.dto.ChainStatisticsResponse;

/** 提供专家链路统计。 */
public interface ChainStatisticsApplicationService {
    ChainStatisticsResponse statistics(ChainStatisticsRequest request);
}
