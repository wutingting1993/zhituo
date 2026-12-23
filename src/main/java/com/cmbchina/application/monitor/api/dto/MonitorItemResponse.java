package com.cmbchina.application.monitor.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

/** 页面展示的分组及接口执行、下游请求两种口径。 */
@Getter
@Builder
@Setter
public class MonitorItemResponse {
    private final String key;
    private String name;
    private String ownerId;
    private String ownerName;
    private final String bucketStart;
    private final String bucketEnd;
    private final double effectiveSeconds;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private MonitorBatchMetricResponse batch;
    private MonitorMetricsResponse execution;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private MonitorMetricsResponse downstream;
}
