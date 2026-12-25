package com.cmbchina.application.monitor.api.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 链路发起时间范围及可选的专家标识。 */
@Getter
@Setter
public class ChainStatisticsRequest {
    @NotBlank
    private String startTime;
    @NotBlank
    private String endTime;
    @Size(max = 256)
    private String expertId;
}
