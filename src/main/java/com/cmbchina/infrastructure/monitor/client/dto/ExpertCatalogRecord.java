package com.cmbchina.infrastructure.monitor.client.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Getter;

/** 外部专家接口的单条响应记录。 */
@Getter
@Builder
public class ExpertCatalogRecord {
    private String agentId;
    private String taskId;
    private String expertName;
    private String visibilityStatus;
    private Integer versionNo;
    private Long versionId;
    private String creatorName;
    private String creatorId;

    /** 可选字段无法读取时留空，不影响专家入选。 */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ExpertCatalogRecord fromJson(JsonNode item) {
        JsonNode number = item.path("versionNo");
        JsonNode id = item.path("versionId");
        return ExpertCatalogRecord.builder().agentId(item.path("agentId").textValue()).taskId(item.path("taskId").textValue())
                .visibilityStatus(item.path("visibilityStatus").textValue()).creatorId(item.path("creatorId").textValue())
                .expertName(item.path("expertName").textValue()).creatorName(item.path("creatorName").textValue())
                .versionNo(number.canConvertToInt() ? number.intValue() : null).versionId(id.canConvertToLong() ? id.longValue() : null).build();
    }
}
