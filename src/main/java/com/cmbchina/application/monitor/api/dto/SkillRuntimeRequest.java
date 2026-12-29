package com.cmbchina.application.monitor.api.dto;

import lombok.Getter;
import lombok.Setter;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Min;

/** 技能执行时间窗和查询维度。 */
@Getter
@Setter
public class SkillRuntimeRequest {
    @NotBlank
    private String startTime;
    @NotBlank
    private String endTime;
    @NotBlank
    @Pattern(regexp = "SUMMARY|SLOW|MODULE|MAIN|TASK|ROUND|DETAIL")
    private String view;
    private String agentId;
    private String traceId;
    private String batchId;
    private String sapId;
    private String bbkId;
    @Pattern(regexp = "LIST|PLAN", flags = Pattern.Flag.CASE_INSENSITIVE)
    private String taskType;
    @Pattern(regexp = "SUCCESS|FAILURE|EMPTY|SKIPPED|CANCELLED")
    private String status;
    @NotNull
    @Min(1)
    private Integer page;
    @NotNull
    private Integer pageSize = 10;
}
