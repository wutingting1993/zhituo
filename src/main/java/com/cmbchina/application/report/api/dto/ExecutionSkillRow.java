package com.cmbchina.application.report.api.dto;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

/** 技能执行明细。 */
@Getter
@Setter
@Builder
public class ExecutionSkillRow {
    private String bbkId;
    private String bbkName;
    private String orgId;
    private String orgName;
    private String skillId;
    private String skillName;
    private long managerCount;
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
    private long planCount;

}
