package com.cmbchina.application.monitor.api.dto;

import lombok.Getter;
import lombok.Builder;
/** 技能运行统计结果，明细维度仅在对应视角返回。 */
@Getter
@Builder
public class SkillRuntimeRow {
    private String category;
    private String label;
    private String agentId;
    private String traceId;
    private String batchId;
    private String sapId;
    private String bbkId;
    private String taskType;
    private String status;
    private String attempt;
    private String parent;
    private String started;
    private String ended;
    private String reason;
    private String agentName;
    private String bbkName;
    private long chains;
    private long managers;
    private long branches;
    private long requests;
    private long lists;
    private long plans;
    private long hits;
    private long modules;
    private long moduleHits;
    private long inputTokens;
    private long outputTokens;
    private long samples;
    private long tokenSamples;
    private Long tokenCoveredRuns;
    private Double elapsedMs;
    private Double avgMs;
    private Double p90Ms;
    private Double p95Ms;
    private Double listP90Ms;
    private Double listP95Ms;
    private Double planP90Ms;
    private Double planP95Ms;
    private Double moduleTotalP90Ms;
    private Double moduleTotalP95Ms;
}
