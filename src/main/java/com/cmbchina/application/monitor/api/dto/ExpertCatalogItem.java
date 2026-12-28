package com.cmbchina.application.monitor.api.dto;

import lombok.Builder;
import lombok.Getter;

/** 监控页面复用的专家检索项。 */
@Getter
@Builder
public class ExpertCatalogItem {
    private String agentId;
    private String taskId;
    private String expertName;
    private String visibilityStatus;
    private Integer versionNo;
    private Long versionId;
    private String creatorName;
    private String creatorId;
}
