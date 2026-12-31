package com.cmbchina.domain.monitor.support;

import java.time.LocalDateTime;

/** 增量重算当前分片的运行明细，返回已提交的上海时间右界。 */
public interface RuntimeRefreshSupport {
    LocalDateTime refresh(LocalDateTime start, LocalDateTime end);
}
