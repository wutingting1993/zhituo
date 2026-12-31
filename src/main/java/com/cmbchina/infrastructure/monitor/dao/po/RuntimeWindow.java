package com.cmbchina.infrastructure.monitor.dao.po;

import com.google.common.collect.Lists;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

/** 一轮增量中按批次编号分页的重算范围。 */
@Getter
@Builder(toBuilder = true)
public class RuntimeWindow {
    private String fromTime;
    private String untilTime;
    private boolean replay;
    private String shard;
    private long version;
    private String cursor;
    private final int pageSize = 10000;
    @Builder.Default
    private List<String> ids = Lists.newArrayList();
    @Builder.Default
    private List<RuntimeAnchor> anchors = Lists.newArrayList();
}
