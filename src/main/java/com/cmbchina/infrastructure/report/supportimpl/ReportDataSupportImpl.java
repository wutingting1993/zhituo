package com.cmbchina.infrastructure.report.supportimpl;
import com.cmbchina.domain.report.model.ReportOrganization;
import com.cmbchina.domain.report.model.ReportAggregate;
import com.cmbchina.infrastructure.report.dao.po.ReportOrganizationPo;
import com.cmbchina.domain.report.model.ReportQuery;
import com.cmbchina.domain.report.support.ReportDataSupport;
import com.cmbchina.domain.report.support.ReportQueryExecutor;
import com.cmbchina.infrastructure.report.dao.mapper.LegacyReportMapper;
import com.cmbchina.infrastructure.report.dao.mapper.ReportStatisticsMapper;
import com.cmbchina.infrastructure.report.dao.mapper.ReportClickHouseMapper;
import com.cmbchina.infrastructure.report.dao.converter.ReportDataConverter;
import com.cmbchina.infrastructure.report.dao.po.ReportPlanSkillPo;
import com.cmbchina.infrastructure.report.dao.po.ReportSkillOptionPo;
import com.cmbchina.infrastructure.report.dao.po.ReportAggregatePo;
import com.cmbchina.infrastructure.report.dao.po.ReportStatisticsPo;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
/** 为报表提供 ClickHouse 聚合和 TDSql 筛选选项。 */
@Component
@ConditionalOnProperty(name = "app.report.mock-enabled", havingValue = "false", matchIfMissing = true)
public class ReportDataSupportImpl implements ReportDataSupport {
    private static final int BATCH_SIZE = 200;

    @Autowired
    private LegacyReportMapper legacyMapper;

    @Autowired
    private ReportStatisticsMapper statisticsMapper;

    @Autowired
    private ReportClickHouseMapper clickHouseMapper;

    @Autowired
    private ReportQueryExecutor queryExecutor;

    @Override
    public List<com.cmbchina.domain.report.model.ReportAggregate> aggregates(ReportQuery query,
            com.cmbchina.domain.report.model.ReportDimension dimension) {
        return clickHouseMapper.aggregateStats(query, dimension, true).stream().map(this::aggregatePo).map(ReportDataConverter::aggregate)
                .collect(Collectors.toList());
    }

    @Override
    public Map<com.cmbchina.domain.report.model.ReportDimension, List<com.cmbchina.domain.report.model.ReportAggregate>> aggregateDimensions(
            ReportQuery query, List<com.cmbchina.domain.report.model.ReportDimension> dimensions, boolean includeTotalActions) {
        List<Callable<List<ReportStatisticsPo>>> queries = Lists.newArrayList();
        for (com.cmbchina.domain.report.model.ReportDimension dimension : dimensions) {
            boolean includeActions = includeTotalActions || dimension != com.cmbchina.domain.report.model.ReportDimension.TOTAL;
            queries.add(() -> clickHouseMapper.aggregateStats(query, dimension, includeActions));
        }
        List<List<ReportStatisticsPo>> rows = queryExecutor.execute(queries);
        Map<com.cmbchina.domain.report.model.ReportDimension, List<com.cmbchina.domain.report.model.ReportAggregate>> result =
                Maps.newLinkedHashMap();
        for (int index = 0; index < dimensions.size(); index++) {
            result.put(dimensions.get(index), rows.get(index).stream().map(this::aggregatePo).map(ReportDataConverter::aggregate)
                    .collect(Collectors.toList()));
        }
        return result;
    }

    @Override
    public List<com.cmbchina.domain.report.model.ReportAggregate> aggregateOptions(ReportQuery query,
            com.cmbchina.domain.report.model.ReportDimension dimension) {
        return clickHouseMapper.aggregateOptions(query, dimension).stream().map(this::aggregatePo).map(ReportDataConverter::aggregate)
                .collect(Collectors.toList());
    }

    @Override
    public com.cmbchina.domain.report.model.ReportStatistics summarize(ReportQuery query) {
        ReportStatisticsPo summary = clickHouseMapper.summaryStats(query);
        ReportAggregatePo row = aggregatePo(summary);
        return ReportDataConverter.summary(com.cmbchina.infrastructure.report.dao.po.ReportSummaryPo.builder().planCount(row.getPlanCount())
                .skillCount(row.getSkillCount()).taskCount(row.getTaskCount()).recommendedCustomerCount(row.getRecommendedCustomerCount())
                .viewedCustomerCount(row.getViewedCustomerCount()).contactedCustomerCount(row.getContactedCustomerCount())
                .userCount(row.getUserCount()).coveredSubBranchCount(row.getCoveredSubBranchCount()).build());
    }

    @Override
    public com.cmbchina.domain.report.model.ReportBranchPage branchPage(ReportQuery query, String sortKey, String sortDir,
            int pageNo, int pageSize, boolean includeRankings) {
        List<ReportStatisticsPo> rows = clickHouseMapper.branchPage(query, sortKey, sortDir, ((long) pageNo - 1) * pageSize, pageSize);
        long total = clickHouseMapper.branchCount(query);
        List<ReportStatisticsPo> rankings = includeRankings ? clickHouseMapper.branchRankings(query) : Lists.newArrayList();
        List<ReportAggregate> pageRows = aggregates(rows);
        List<ReportAggregate> topRows = aggregates(rankings.stream().filter(row -> row.getTopRank() <= 10)
                .sorted(java.util.Comparator.comparingLong(ReportStatisticsPo::getTopRank)).collect(Collectors.toList()));
        List<ReportAggregate> bottomRows = aggregates(rankings.stream().filter(row -> row.getBottomRank() <= 10)
                .sorted(java.util.Comparator.comparingLong(ReportStatisticsPo::getBottomRank)).collect(Collectors.toList()));
        return com.cmbchina.domain.report.model.ReportBranchPage.builder().total(total).rows(pageRows).topRows(topRows)
                .bottomRows(bottomRows).build();
    }

    private List<ReportAggregate> aggregates(List<ReportStatisticsPo> rows) {
        return rows.stream().map(this::aggregatePo).map(ReportDataConverter::aggregate).collect(Collectors.toList());
    }

    private ReportAggregatePo aggregatePo(ReportStatisticsPo row) {
        return ReportAggregatePo.builder().key(row.getKey()).secondKey(row.getSecondKey()).day(row.getDay())
                .bbkId(row.getBbkId()).bbkName(row.getBbkName()).orgId(row.getOrgId()).orgName(row.getOrgName())
                .sapId(row.getSapId()).userName(row.getUserName()).level(row.getLevel()).planId(row.getPlanId())
                .skillId(row.getSkillId()).skillName(row.getSkillName()).planCount(row.getPlanCount()).skillCount(row.getSkillCount())
                .taskCount(row.getTaskCount()).recommendedCustomerCount(row.getRecommendedCustomerCount())
                .viewedCustomerCount(row.getViewedCustomerCount()).insightCustomerCount(row.getInsightCustomerCount())
                .actionCustomerCount(row.getActionCustomerCount())
                .callCustomerCount(row.getCallCustomerCount()).viewClickCount(row.getViewClickCount())
                .insightClickCount(row.getInsightClickCount()).callClickCount(row.getCallClickCount())
                .contactedCustomerCount(row.getContactedCustomerCount())
                .userCount(row.getUserCount()).coveredSubBranchCount(row.getCoveredSubBranchCount()).build();
    }

    @Override
    public List<ReportOrganization> findFilterOrganizations() {
        return legacyMapper.filterOrganizations().stream().map(row -> ReportOrganization.builder().bbkId(row.getBbkId()).bbkName(row.getBbkName())
                .orgId(row.getOrgId()).orgName(row.getOrgName()).build()).collect(Collectors.toList());
    }

    @Override
    public List<com.cmbchina.domain.report.model.ReportSkillOption> findFilterSkills(String bbkId, String orgId) {
        Map<String, ReportSkillOptionPo> skills = Maps.newTreeMap();
        if (bbkId == null && orgId == null) {
            for (ReportSkillOptionPo row : statisticsMapper.filterSkills()) {
                skills.put(row.getId(), row);
            }
        } else {
            for (List<ReportPlanSkillPo> batch : Lists.partition(legacyMapper.filterPlanSkills(bbkId, orgId), BATCH_SIZE)) {
                for (ReportSkillOptionPo row : statisticsMapper.filterTaskSkills(batch)) {
                    skills.merge(row.getId(), row, this::skillName);
                }
            }
        }
        return skills.values().stream()
                .map(row -> com.cmbchina.domain.report.model.ReportSkillOption.builder().id(row.getId()).name(row.getName()).build())
                .collect(Collectors.toList());
    }

    private ReportSkillOptionPo skillName(ReportSkillOptionPo left, ReportSkillOptionPo right) {
        if (left.getName() == null) {
            return right;
        }
        if (right.getName() == null) {
            return left;
        }
        return left.getName().compareTo(right.getName()) <= 0 ? left : right;
    }

    @Override
    public List<String> findFilterLevels() {
        return legacyMapper.filterLevels();
    }

    @Override
    public ReportOrganization findOrganization(ReportQuery query) {
        ReportOrganizationPo row = clickHouseMapper.organization(query);
        if (row == null) {
            return ReportOrganization.builder().bbkId(query.getBbkId()).orgId(query.getOrgId()).build();
        }
        return ReportOrganization.builder().bbkId(row.getBbkId()).bbkName(row.getBbkName()).orgId(row.getOrgId()).orgName(row.getOrgName()).build();
    }
}
