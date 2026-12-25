package com.cmbchina.application.monitor.api.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

/** 链路视图的汇总和明细分组。 */
@Getter
@Builder
public class ChainStatisticsResponse {
    private final Metrics summary;
    private final List<Point> trend;
    private final List<Coverage> interfaces;
    private final List<Expert> experts;

    /** 按发起时间统计的链路数及有效耗时样本。 */
    @Getter
    @Builder
    public static class Metrics {
        private final long total;
        private final long success;
        private final long failure;
        private final long cancelled;
        private final long pending;
        private final long unknown;
        private final long elapsedSamples;
        private final Double avgMillis;
        private final Long p95Millis;
    }

    /** 单个趋势时段的链路统计。 */
    @Getter
    @Builder
    public static class Point {
        private final String minute;
        private final Long p90Millis;
        @JsonUnwrapped
        private final Metrics metrics;
    }

    /** 各专家使用的配置接口与链路统计。 */
    @Getter
    @Builder
    public static class Expert {
        private final String expertId;
        private final String expertName;
        private final Long p90Millis;
        @JsonUnwrapped
        private final Metrics metrics;
        private final List<Coverage> interfaces;
    }

    /** 使用配置接口的去重链路数。 */
    @Getter
    @Builder
    public static class Coverage {
        private final String interfaceId;
        private final String interfaceName;
        private final long chainCount;
    }
}
