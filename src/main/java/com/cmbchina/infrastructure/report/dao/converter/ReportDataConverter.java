package com.cmbchina.infrastructure.report.dao.converter;
import com.cmbchina.domain.report.model.ReportRelation;
/** 持久化记录到领域数据的边界转换。 */
public final class ReportDataConverter {
    private ReportDataConverter() {
    }

    /** 转换分组统计结果，不携带客户明细。 */
    public static com.cmbchina.domain.report.model.ReportAggregate aggregate(com.cmbchina.infrastructure.report.dao.po.ReportAggregatePo row) {
        com.cmbchina.domain.report.model.ReportStatistics statistics = com.cmbchina.domain.report.model.ReportStatistics.builder()
                .planCount(row.getPlanCount()).skillCount(row.getSkillCount()).taskCount(row.getTaskCount())
                .scheduledTaskCount(row.getScheduledTaskCount()).executedTaskCount(row.getExecutedTaskCount())
                .pendingTaskCount(row.getPendingTaskCount()).failedTaskCount(row.getFailedTaskCount())
                .recommendedCustomerCount(row.getRecommendedCustomerCount()).viewedCustomerCount(row.getViewedCustomerCount())
                .contactedCustomerCount(row.getContactedCustomerCount()).userCount(row.getUserCount())
                .coveredSubBranchCount(row.getCoveredSubBranchCount()).build();
        ReportRelation relation = ReportRelation.builder().bbkId(row.getBbkId()).bbkName(row.getBbkName()).orgId(row.getOrgId())
                .orgName(row.getOrgName()).sapId(row.getSapId()).userName(row.getUserName()).level(row.getLevel()).planId(row.getPlanId())
                .skillId(row.getSkillId()).skillName(row.getSkillName()).build();
        return com.cmbchina.domain.report.model.ReportAggregate.builder().key(row.getKey()).secondKey(row.getSecondKey()).day(row.getDay())
                .relation(relation)
                .metrics(com.cmbchina.domain.report.model.ExecutionMetrics.builder().statistics(statistics)
                        .actionCustomerCount(row.getActionCustomerCount())
                        .insightCustomerCount(row.getInsightCustomerCount()).callCustomerCount(row.getCallCustomerCount())
                        .viewClickCount(row.getViewClickCount()).insightClickCount(row.getInsightClickCount())
                        .callClickCount(row.getCallClickCount()).build())
                .myCount(row.getMyCount()).branchCount(row.getBranchCount()).presidentCount(row.getPresidentCount())
                .assignedManagerCount(row.getAssignedManagerCount()).participantCount(row.getParticipantCount()).build();
    }

    /** 转换数据库聚合结果。 */
    public static com.cmbchina.domain.report.model.ReportStatistics summary(com.cmbchina.infrastructure.report.dao.po.ReportSummaryPo row) {
        com.cmbchina.domain.report.model.MostUsedSkill skill = row.getMostUsedSkillId() == null
                ? null
                : com.cmbchina.domain.report.model.MostUsedSkill.builder().id(row.getMostUsedSkillId()).name(row.getMostUsedSkillName())
                        .userCount(row.getMostUsedSkillUserCount()).build();
        return com.cmbchina.domain.report.model.ReportStatistics.builder().planCount(row.getPlanCount()).skillCount(row.getSkillCount())
                .taskCount(row.getTaskCount()).scheduledTaskCount(row.getScheduledTaskCount()).executedTaskCount(row.getExecutedTaskCount())
                .pendingTaskCount(row.getPendingTaskCount()).failedTaskCount(row.getFailedTaskCount())
                .recommendedCustomerCount(row.getRecommendedCustomerCount()).viewedCustomerCount(row.getViewedCustomerCount())
                .contactedCustomerCount(row.getContactedCustomerCount()).userCount(row.getUserCount())
                .coveredSubBranchCount(row.getCoveredSubBranchCount()).mostUsedSkill(skill).build();
    }
}
