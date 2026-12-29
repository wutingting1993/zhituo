package com.cmbchina.domain.monitor.model;

import com.google.common.collect.Lists;
import java.util.List;
import lombok.Getter;
import lombok.Builder;
/** 技能执行时间窗和查询维度。 */
@Getter
@Builder
public class RuntimeFilter {
    private String startTime;
    private String endTime;
    private String eventsUntil;
    private String view;
    private String agentId;
    private String traceId;
    private String batchId;
    private String sapId;
    @Builder.Default
    private List<String> bbkIds = Lists.newArrayList();
    private String taskType;
    private String status;
    private long offset;
    private int pageSize;
}
