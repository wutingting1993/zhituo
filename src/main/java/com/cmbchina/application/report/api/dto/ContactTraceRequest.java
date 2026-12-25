package com.cmbchina.application.report.api.dto;

import java.time.LocalDate;
import java.util.List;
import javax.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** 真实接触链路筛选，技能仅允许来自配置范围。 */
@Getter
@Setter
public class ContactTraceRequest {
    @NotNull(message = "开始日期不能为空")
    private LocalDate startDate;
    @NotNull(message = "结束日期不能为空")
    private LocalDate endDate;
    private String bbkId;
    private String orgId;
    private String level;
    private List<String> insuranceSkillIds;
    private List<String> customerUpgradeSkillIds;
}
