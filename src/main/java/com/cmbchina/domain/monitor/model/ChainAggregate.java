package com.cmbchina.domain.monitor.model;

import lombok.Getter;
import lombok.Setter;

/** 单个统计维度的链路聚合结果。 */
@Getter
@Setter
public class ChainAggregate {
    private String category;
    private String groupKey;
    private String interfaceId;
    private long total;
    private long success;
    private long failure;
    private long cancelled;
    private long pending;
    private long unknownCount;
    private long elapsedSamples;
    private Double avgMillis;
    private Long p90Millis;
    private Long p95Millis;
}
