package com.cmbchina.infrastructure.monitor.client.dto;

import com.google.common.collect.Lists;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** 全量专家接口响应。 */
@Getter
@Setter
public class ExpertCatalogResponse {
    private List<ExpertCatalogRecord> experts = Lists.newArrayList();
}
