package com.cmbchina.application.monitor.api.dto;

import lombok.Builder;
import lombok.Getter;

/** 错误类型配置列表项。 */
@Getter
@Builder
public class ErrorTypeRow {
    private String id;
    private String name;
    private String expression;
    private int priority;
    private boolean enabled;
}
