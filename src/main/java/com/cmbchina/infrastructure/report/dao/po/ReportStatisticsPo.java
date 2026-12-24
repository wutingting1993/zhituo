package com.cmbchina.infrastructure.report.dao.po;

import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 当前报表统计事实的数据库分组结果。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReportStatisticsPo {
    private String key;
    private String secondKey;
    private String bbkId;
    private String bbkName;
    private String orgId;
    private String orgName;
    private String sapId;
    private String userName;
    private String level;
    private String planId;
    private String skillId;
    private String skillName;
    private LocalDate day;
    private long planCount;
    private long skillCount;
    private long taskCount;
    private long recommendedCustomerCount;
    private long viewedCustomerCount;
    private long actionCustomerCount;
    private long insightCustomerCount;
    private long callCustomerCount;
    private long viewClickCount;
    private long insightClickCount;
    private long callClickCount;
    private long contactedCustomerCount;
    private long userCount;
    private long coveredSubBranchCount;
    private long totalCount;
    private long topRank;
    private long bottomRank;
    private String recordType;
}
