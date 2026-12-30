package com.cmbchina.infrastructure.monitor.dao.po;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 分片最近完成的入库窗口和写入权。 */
@Getter
@Setter
public class RuntimeCheckpoint {
    private LocalDateTime throughTime;
    private long version;
    private boolean running;
}
