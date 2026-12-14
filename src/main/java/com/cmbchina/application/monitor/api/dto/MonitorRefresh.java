package com.cmbchina.application.monitor.api.dto;

import java.math.BigDecimal;
import javax.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

/** 指定离线更新的周期、偏移和小时窗口。 */
@Getter
@Setter
public class MonitorRefresh {
    @NotBlank
    private String periodType;
    private long offset;
    private BigDecimal hours;
}
