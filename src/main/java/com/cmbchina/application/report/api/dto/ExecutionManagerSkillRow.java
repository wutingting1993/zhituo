package com.cmbchina.application.report.api.dto;

import java.math.BigDecimal;
import lombok.Builder;
import lombok.Getter;

/** 客户经理与技能组合粒度的导出行。 */
@Getter
@Builder
public class ExecutionManagerSkillRow {
    private String bbkId;
    private String bbkName;
    private String orgId;
    private String orgName;
    private String sapId;
    private String userName;
    private String level;
    private String skillId;
    private String skillName;
    private long taskCount;
    private long recommendedCustomerCount;
    private long viewCustomerCount;
    private long insightCustomerCount;
    private long callCustomerCount;
    private long viewClickCount;
    private long insightClickCount;
    private long callClickCount;
    private long contactCustomerCount;
    private BigDecimal viewRate;
    private BigDecimal insightRate;
    private BigDecimal callRate;
    private BigDecimal contactRate;
}
