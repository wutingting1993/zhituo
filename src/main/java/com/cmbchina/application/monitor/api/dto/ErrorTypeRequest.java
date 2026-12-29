package com.cmbchina.application.monitor.api.dto;

import javax.validation.constraints.Min;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 新增时省略标识，更新时提供原标识。 */
@Getter
@Setter
public class ErrorTypeRequest {
    @Pattern(regexp = "[0-9a-f]{16}")
    private String id;
    @NotBlank
    @Size(max = 64)
    private String name;
    @NotBlank
    @Size(max = 512)
    private String expression;
    @NotNull
    @Min(1)
    private Integer priority;
    @NotNull
    private Boolean enabled;
}
