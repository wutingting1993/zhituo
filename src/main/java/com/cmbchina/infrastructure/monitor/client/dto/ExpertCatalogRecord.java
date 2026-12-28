package com.cmbchina.infrastructure.monitor.client.dto;

import lombok.Getter;
import lombok.Setter;

/** 外部专家接口的单条响应记录。 */
@Getter
@Setter
public class ExpertCatalogRecord {
    private String agentId;
    private String taskId;
    private String expertName;
    private String visibilityStatus;
    private Integer versionNo;
    private Long versionId;
    private String creatorName;
    private String creatorId;
}
