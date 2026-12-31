package com.cmbchina.application.monitor.api.dto;

import lombok.Getter;
import lombok.Setter;

/** 两个边界均省略时按入库检查点刷新，否则按上海事件发生时间补算。 */
@Getter
@Setter
public class RuntimeRefreshRequest {
    private String startTime;
    private String endTime;
}
