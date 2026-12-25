package com.cmbchina.application.report.api.dto;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

/** 支行执行指标。 */
@Getter
@Setter
@Builder
public class ExecutionBranchRow {
    private String bbkId;
    private String bbkName;
    private String orgId;
    private String orgName;
    private long skillCount;
    @JsonUnwrapped
    private ExecutionMetricsResponse metrics;
}
