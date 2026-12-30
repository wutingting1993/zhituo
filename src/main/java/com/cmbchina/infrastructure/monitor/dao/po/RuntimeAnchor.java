package com.cmbchina.infrastructure.monitor.dao.po;

import lombok.Getter;
import lombok.Setter;

/** 批次已有锚点与原始事件覆盖。 */
@Getter
@Setter
public class RuntimeAnchor {
    private String batchId;
    private String anchorDay;
    private long dates;
    private long events;
}
