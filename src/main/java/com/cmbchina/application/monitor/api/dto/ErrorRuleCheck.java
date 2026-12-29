package com.cmbchina.application.monitor.api.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 样例仅用于试匹配。 */
@Getter
@Setter
public class ErrorRuleCheck {
    @NotBlank
    @Size(max = 512)
    private String expression;
    @Size(max = 4096)
    private String sample;
}
