package com.cmbchina.application.monitor.api.dto;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

/** 删除指定错误类型。 */
@Getter
@Setter
public class ErrorTypeId {
    @NotNull
    @Pattern(regexp = "[0-9a-f]{16}")
    private String id;
}
