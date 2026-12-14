package com.cmbchina.application.report.api.dto;
import java.math.BigDecimal;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
/** 支行查看率排行行。 */
@Getter
@Setter
@Builder
public class AttentionBranchRow {
    private String bbkId;
    private String bbkName;
    private String orgId;
    private String orgName;
    private long recommendedCustomerCount;
    private long viewCustomerCount;
    private long contactCustomerCount;
    private BigDecimal viewRate;
    private BigDecimal contactRate;
}
