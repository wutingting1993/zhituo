package com.cmbchina.domain.monitor.model;

import lombok.Builder;
import lombok.Getter;

/** 按优先级匹配入口错误信息的规则。 */
@Getter
@Builder
public class ErrorType {
    private String id;
    private String name;
    private String expression;
    private int priority;
    private boolean enabled;
}
