package com.cmbchina.application.report.service;
import com.cmbchina.application.report.api.ExecutionReportApplicationService;
import com.cmbchina.application.report.api.dto.ExecutionTrendPoint;
import com.cmbchina.application.report.api.dto.ExecutionTrendResponse;
import com.cmbchina.application.report.api.dto.SkillParticipationRequest;
import com.cmbchina.application.report.api.dto.SkillParticipationRow;
import com.cmbchina.application.report.api.dto.SkillParticipationResponse;
import com.cmbchina.application.report.api.dto.AttentionBranchRow;
import com.cmbchina.application.report.api.dto.AttentionBranchesResponse;
import com.cmbchina.application.report.api.dto.ExecutionBranchRow;
import com.cmbchina.application.report.api.dto.ExecutionExportResponse;
import com.cmbchina.application.report.api.dto.ExecutionManagerSkillRow;
import com.cmbchina.application.report.api.dto.ExecutionBranchesRequest;
import com.cmbchina.application.report.api.dto.ExecutionBranchesResponse;
import com.cmbchina.application.report.api.dto.ExecutionBranchRankingsResponse;
import com.cmbchina.domain.report.model.ReportBranchPage;
import com.cmbchina.domain.report.model.ReportBranchRankings;
import com.cmbchina.application.report.api.dto.ExecutionDetailsRequest;
import com.cmbchina.application.report.api.dto.ExecutionLossResponse;
import com.cmbchina.application.report.api.dto.ExecutionManagerDetailsResponse;
import com.cmbchina.application.report.api.dto.ExecutionManagerRow;
import com.cmbchina.application.report.api.dto.ExecutionManagerSummary;
import com.cmbchina.application.report.api.dto.ExecutionMetricsResponse;
import com.cmbchina.application.report.api.dto.ExecutionOverviewResponse;
import com.cmbchina.application.report.api.dto.ExecutionSkillDetailsResponse;
import com.cmbchina.application.report.api.dto.ExecutionSkillOption;
import com.cmbchina.application.report.api.dto.ExecutionSkillRow;
import com.cmbchina.application.report.api.dto.ExecutionSkillSummary;
import com.cmbchina.application.report.api.dto.ReportSummaryRequest;
import com.cmbchina.domain.report.model.ReportAggregate;
import com.cmbchina.domain.report.model.ReportDimension;
import com.cmbchina.domain.report.model.ExecutionMetrics;
import com.cmbchina.domain.report.model.ReportOrganization;
import com.cmbchina.domain.report.model.ReportQuery;
import com.cmbchina.domain.report.model.ReportRelation;
import com.cmbchina.domain.report.model.ReportStatistics;
import com.cmbchina.domain.report.support.ExecutionCalculations;
import com.cmbchina.domain.report.support.ReportDataSupport;
import com.cmbchina.domain.report.support.ReportQueryExecutor;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
/** 复用存量执行链路，按机构、人员和技能独立去重。 */
@Service
public class ExecutionReportApplicationServiceImpl implements ExecutionReportApplicationService {
    private static final int DEFAULT_PARTICIPATION_TOP_N = 5;
    private static final int ATTENTION_LIMIT = 10;
    private static final List<String> SORT_KEYS = java.util.Collections.unmodifiableList(
            Lists.newArrayList("skillCount", "taskCount", "recommendedCustomerCount", "viewRate", "insightRate", "callRate", "contactRate"));
    @Autowired
    private ReportDataSupport data;

    @Autowired
    private ReportQueryExecutor queryExecutor;

    @Override
    public ExecutionTrendResponse trend(ReportSummaryRequest request) {
        Map<LocalDate, ExecutionMetrics> daily = data.aggregates(query(request), ReportDimension.DAY, false, false).stream()
                .collect(Collectors.toMap(ReportAggregate::getDay, ReportAggregate::getMetrics));
        List<ExecutionTrendPoint> points = Lists.newArrayList();
        LocalDate day = request.getStartDate();
        while (true) {
            points.add(ExecutionTrendPoint.builder().date(day).metrics(response(daily.getOrDefault(day, emptyMetrics()))).build());
            if (day.equals(request.getEndDate())) {
                break;
            }
            day = day.plusDays(1);
        }
        return ExecutionTrendResponse.builder().dailyPoints(points).build();
    }

    @Override
    public SkillParticipationResponse participation(SkillParticipationRequest request) {
        String key = request.getSortKey() == null ? "participantCount" : request.getSortKey();
        int topN = request.getTopN() == null ? DEFAULT_PARTICIPATION_TOP_N : request.getTopN();
        if (!Lists.newArrayList("participantCount", "participationRate", "assignedManagerCount").contains(key)) {
            throw invalid("技能参与度排序字段不支持");
        }
        ReportQuery filters = query(request.getFilters());
        List<SkillParticipationRow> rows = data.participation(filters).stream()
                .map(row -> SkillParticipationRow.builder().skillId(row.getKey()).skillName(row.getRelation().getSkillName())
                        .participantCount(row.getParticipantCount()).assignedManagerCount(row.getAssignedManagerCount())
                        .participationRate(ExecutionCalculations.rate(row.getParticipantCount(), row.getAssignedManagerCount())).build())
                .collect(Collectors.toList());
        rows.sort(participationComparator(key).thenComparing(SkillParticipationRow::getSkillId));
        return SkillParticipationResponse.builder().rows(Lists.newArrayList(rows.subList(0, Math.min(topN, rows.size())))).build();
    }

    private Comparator<SkillParticipationRow> participationComparator(String key) {
        if ("participationRate".equals(key)) {
            return (left, right) -> ExecutionCalculations.compare(right.getParticipantCount(), right.getAssignedManagerCount(),
                    left.getParticipantCount(), left.getAssignedManagerCount());
        }
        return "assignedManagerCount".equals(key)
                ? Comparator.comparingLong(SkillParticipationRow::getAssignedManagerCount).reversed()
                : Comparator.comparingLong(SkillParticipationRow::getParticipantCount).reversed();
    }

    @Override
    public AttentionBranchesResponse attention(ReportSummaryRequest request) {
        ReportQuery currentQuery = query(ReportSummaryRequest.builder().startDate(request.getStartDate()).endDate(request.getEndDate())
                .bbkId(request.getBbkId()).build());
        List<AttentionBranchRow> rows = Lists.newArrayList();
        for (ReportAggregate group : data.aggregates(currentQuery, ReportDimension.BRANCH, false, false)) {
            ExecutionMetrics current = group.getMetrics();
            ReportStatistics stats = current.getStatistics();
            if (stats.getRecommendedCustomerCount() > 0) {
                ExecutionMetricsResponse metrics = response(current);
                rows.add(AttentionBranchRow.builder().bbkId(group.getRelation().getBbkId()).bbkName(group.getRelation().getBbkName())
                        .orgId(group.getRelation().getOrgId()).orgName(group.getRelation().getOrgName())
                        .recommendedCustomerCount(stats.getRecommendedCustomerCount()).viewCustomerCount(stats.getViewedCustomerCount())
                        .contactCustomerCount(stats.getContactedCustomerCount()).viewRate(metrics.getViewRate()).contactRate(metrics.getContactRate())
                        .build());
            }
        }
        rows.sort((left, right) -> {
            int result = ExecutionCalculations.compare(left.getViewCustomerCount(), left.getRecommendedCustomerCount(),
                    right.getViewCustomerCount(), right.getRecommendedCustomerCount());
            return result != 0 ? result : Comparator.comparingLong(AttentionBranchRow::getRecommendedCustomerCount).reversed()
                    .thenComparing(AttentionBranchRow::getBbkId).thenComparing(AttentionBranchRow::getOrgId).compare(left, right);
        });
        return AttentionBranchesResponse.builder().totalCount(rows.size())
                .rows(Lists.newArrayList(rows.subList(0, Math.min(ATTENTION_LIMIT, rows.size())))).build();
    }

    @Override
    public ExecutionOverviewResponse overview(ReportSummaryRequest request) {
        ExecutionMetrics metrics = load(request);
        ReportStatistics totals = metrics.getStatistics();
        return ExecutionOverviewResponse.builder().metrics(response(metrics))
                .actionCustomerCount(metrics.getActionCustomerCount())
                .actionContactRate(ExecutionCalculations.rate(totals.getContactedCustomerCount(), metrics.getActionCustomerCount()))
                .managerCount(totals.getUserCount())
                .customersPerTask(ExecutionCalculations.divide(totals.getRecommendedCustomerCount(), totals.getTaskCount(), 1))
                .averageTaskCount(average(totals.getTaskCount(), totals.getUserCount()))
                .averageRecommendedCustomerCount(average(totals.getRecommendedCustomerCount(), totals.getUserCount()))
                .averageContactCustomerCount(average(totals.getContactedCustomerCount(), totals.getUserCount())).largestLoss(loss(metrics)).build();
    }

    private Long average(long count, long users) {
        BigDecimal value = ExecutionCalculations.divide(count, users, 0);
        return value == null ? null : value.longValueExact();
    }

    private ExecutionMetrics load(ReportSummaryRequest request) {
        return total(query(request));
    }

    private ExecutionMetrics total(ReportQuery query) {
        List<ReportAggregate> rows = data.aggregates(query, ReportDimension.TOTAL, false, false);
        return rows.isEmpty() ? emptyMetrics() : rows.get(0).getMetrics();
    }

    private ExecutionMetrics emptyMetrics() {
        return ExecutionMetrics.builder().statistics(ReportStatistics.builder().build()).build();
    }

    private ReportQuery query(ReportSummaryRequest request) {
        if (request.getStartDate().isAfter(request.getEndDate())) {
            throw invalid("开始日期不能晚于结束日期");
        }
        if (request.getSkillIds().size() > 1) {
            throw invalid("技能筛选仅支持单选");
        }
        return ReportQuery.builder().bbkId(request.getBbkId()).orgId(request.getOrgId()).level(request.getLevel()).skillIds(request.getSkillIds())
                .startDate(request.getStartDate()).endDate(request.getEndDate()).build();
    }

    private BusinessException invalid(String message) {
        return new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), message, null);
    }

    private ExecutionMetricsResponse response(ExecutionMetrics metrics) {
        ReportStatistics s = metrics.getStatistics();
        long customers = s.getRecommendedCustomerCount();
        return ExecutionMetricsResponse.builder().taskCount(s.getTaskCount())
                .recommendedCustomerCount(customers).viewCustomerCount(s.getViewedCustomerCount())
                .insightCustomerCount(metrics.getInsightCustomerCount()).callCustomerCount(metrics.getCallCustomerCount())
                .contactCustomerCount(s.getContactedCustomerCount()).viewRate(ExecutionCalculations.rate(s.getViewedCustomerCount(), customers))
                .insightRate(ExecutionCalculations.rate(metrics.getInsightCustomerCount(), customers))
                .callRate(ExecutionCalculations.rate(metrics.getCallCustomerCount(), customers))
                .contactRate(ExecutionCalculations.rate(s.getContactedCustomerCount(), customers)).build();
    }

    private ExecutionLossResponse loss(ExecutionMetrics metrics) {
        long recommended = metrics.getStatistics().getRecommendedCustomerCount();
        long[] sources = {metrics.getStatistics().getTaskCount(), recommended, metrics.getActionCustomerCount()};
        long[] targets = {recommended, metrics.getActionCustomerCount(), metrics.getStatistics().getContactedCustomerCount()};
        String[] fromStages = {"task", "recommended", "action"};
        String[] toStages = {"recommended", "action", "contact"};
        int best = -1;
        for (int index = 0; index < sources.length; index++) {
            if (sources[index] > 0 && (best < 0 || ExecutionCalculations.compare(sources[index] - targets[index], sources[index],
                    sources[best] - targets[best], sources[best]) > 0)) {
                best = index;
            }
        }
        return best < 0
                ? null
                : ExecutionLossResponse.builder().fromStage(fromStages[best]).toStage(toStages[best])
                        .customerDifference(sources[best] - targets[best])
                        .lossRate(ExecutionCalculations.rate(sources[best] - targets[best], sources[best])).build();
    }

    @Override
    public ExecutionBranchesResponse branches(ExecutionBranchesRequest request) {
        String key = request.getSortKey() == null ? "viewRate" : request.getSortKey();
        String direction = request.getSortDir() == null ? "desc" : request.getSortDir();
        if (!SORT_KEYS.contains(key) || !Lists.newArrayList("asc", "desc").contains(direction)) {
            throw invalid("排序字段或方向不支持，请使用约定的排序字段及asc或desc");
        }
        if (request.getPageNo() < 1 || request.getPageSize() < 1 || request.getPageSize() > 200) {
            throw invalid("页码必须大于0，每页条数须为1至200");
        }
        ReportBranchPage page = data.branchPage(query(request.getFilters()), key, direction, request.getPageNo(), request.getPageSize(),
                request.isIncludeRankings());
        return ExecutionBranchesResponse.builder().total(page.getTotal()).pageNo(request.getPageNo()).pageSize(request.getPageSize())
                .rows(page.getRows().stream().map(group -> branchRow(group.getRelation(), group.getMetrics())).collect(Collectors.toList()))
                .topRows(page.getTopRows().stream().map(group -> branchRow(group.getRelation(), group.getMetrics())).collect(Collectors.toList()))
                .bottomRows(page.getBottomRows().stream().map(group -> branchRow(group.getRelation(), group.getMetrics()))
                        .collect(Collectors.toList()))
                .build();
    }

    @Override
    public ExecutionExportResponse export(ReportSummaryRequest request) {
        Map<ReportDimension, List<ReportAggregate>> groups = data.aggregateDimensions(query(request),
                Lists.newArrayList(ReportDimension.BRANCH, ReportDimension.EXPORT_SKILL, ReportDimension.EXPORT_MANAGER,
                        ReportDimension.EXPORT_MANAGER_SKILL), false);
        Map<String, List<ExecutionSkillOption>> options = groups.get(ReportDimension.EXPORT_MANAGER_SKILL).stream()
                .collect(Collectors.groupingBy(ReportAggregate::getKey, Collectors.mapping(skill -> ExecutionSkillOption.builder()
                        .skillId(skill.getRelation().getSkillId()).skillName(skill.getRelation().getSkillName()).build(),
                        Collectors.toList())));
        List<ExecutionManagerRow> managers = groups.get(ReportDimension.EXPORT_MANAGER).stream()
                .map(group -> managerRow(group, options.getOrDefault(group.getKey(), Lists.newArrayList())))
                .collect(Collectors.toList());
        List<ExecutionManagerSkillRow> managerSkills = groups.get(ReportDimension.EXPORT_MANAGER_SKILL).stream()
                .map(group -> managerSkillRow(group)).collect(Collectors.toList());
        return ExecutionExportResponse.builder()
                .branches(groups.get(ReportDimension.BRANCH).stream()
                        .map(group -> branchRow(group.getRelation(), group.getMetrics())).collect(Collectors.toList()))
                .skills(groups.get(ReportDimension.EXPORT_SKILL).stream().map(this::skillRow).collect(Collectors.toList()))
                .managers(managers).managerSkills(managerSkills).build();
    }

    private ExecutionManagerSkillRow managerSkillRow(ReportAggregate group) {
        ReportRelation relation = group.getRelation();
        ExecutionMetricsResponse metrics = response(group.getMetrics());
        return ExecutionManagerSkillRow.builder().bbkId(relation.getBbkId()).bbkName(relation.getBbkName())
                .orgId(relation.getOrgId()).orgName(relation.getOrgName()).sapId(relation.getSapId())
                .userName(relation.getUserName()).level(relation.getLevel()).skillId(relation.getSkillId())
                .skillName(relation.getSkillName()).taskCount(metrics.getTaskCount())
                .recommendedCustomerCount(metrics.getRecommendedCustomerCount()).viewCustomerCount(metrics.getViewCustomerCount())
                .insightCustomerCount(metrics.getInsightCustomerCount()).callCustomerCount(metrics.getCallCustomerCount())
                .contactCustomerCount(metrics.getContactCustomerCount()).viewRate(metrics.getViewRate())
                .insightRate(metrics.getInsightRate()).callRate(metrics.getCallRate()).contactRate(metrics.getContactRate()).build();
    }

    @Override
    public ExecutionBranchRankingsResponse branchRankings(ReportSummaryRequest request) {
        ReportQuery validated = query(request);
        ReportBranchRankings rankings = data.branchRankings(validated);
        return ExecutionBranchRankingsResponse.builder()
                .topRows(rankings.getTopRows().stream().map(group -> branchRow(group.getRelation(), group.getMetrics()))
                        .collect(Collectors.toList()))
                .bottomRows(rankings.getBottomRows().stream().map(group -> branchRow(group.getRelation(), group.getMetrics()))
                        .collect(Collectors.toList())).build();
    }

    private ExecutionBranchRow branchRow(ReportRelation relation, ExecutionMetrics current) {
        return ExecutionBranchRow.builder().bbkId(relation.getBbkId()).bbkName(relation.getBbkName()).orgId(relation.getOrgId())
                .orgName(relation.getOrgName()).skillCount(current.getStatistics().getSkillCount()).metrics(response(current)).build();
    }

    private ReportQuery scoped(ExecutionDetailsRequest request) {
        ReportSummaryRequest filters = request.getFilters();
        if (filters.getBbkId() != null && !filters.getBbkId().equals(request.getScopeBbkId())
                || filters.getOrgId() != null && !filters.getOrgId().equals(request.getScopeOrgId())) {
            throw invalid("下钻机构超出当前检索范围");
        }
        return query(ReportSummaryRequest.builder().startDate(filters.getStartDate()).endDate(filters.getEndDate()).bbkId(request.getScopeBbkId())
                .orgId(request.getScopeOrgId()).level(filters.getLevel()).skillIds(filters.getSkillIds()).build());
    }

    @Override
    public ExecutionManagerDetailsResponse managers(ExecutionDetailsRequest request) {
        ReportQuery scopedQuery = scoped(request);
        Future<ReportOrganization> organizationQuery = queryExecutor.submit(
                () -> data.findOrganization(scopedQuery));
        Future<List<ReportAggregate>> optionsQuery = null;
        try {
            optionsQuery = queryExecutor.submit(() -> data.aggregateOptions(scopedQuery, ReportDimension.MANAGER_SKILL, false, false));
            Map<ReportDimension, List<ReportAggregate>> dimensionData = data.aggregateDimensions(scopedQuery,
                    Lists.newArrayList(ReportDimension.TOTAL, ReportDimension.MANAGER), true);
            ReportOrganization organization = queryExecutor.await(organizationQuery);
            List<ReportAggregate> totals = dimensionData.get(ReportDimension.TOTAL);
            ExecutionMetrics current = totals.isEmpty() ? emptyMetrics() : totals.get(0).getMetrics();
            ExecutionMetricsResponse total = response(current);
            ReportStatistics summary = current.getStatistics();
            Map<String, List<ExecutionSkillOption>> options = queryExecutor.await(optionsQuery).stream()
                    .collect(Collectors.groupingBy(ReportAggregate::getKey, Collectors.mapping(row -> ExecutionSkillOption.builder()
                            .skillId(row.getRelation().getSkillId()).skillName(row.getRelation().getSkillName()).build(), Collectors.toList())));
            List<ExecutionManagerRow> rows = Lists.newArrayList();
            for (ReportAggregate group : dimensionData.get(ReportDimension.MANAGER)) {
                rows.add(managerRow(group, options.getOrDefault(group.getKey(), Lists.newArrayList())));
            }
            rows.sort(Comparator.comparingLong(ExecutionManagerRow::getTaskCount).reversed().thenComparing(ExecutionManagerRow::getSapId));
            return ExecutionManagerDetailsResponse.builder().bbkId(request.getScopeBbkId()).orgId(request.getScopeOrgId())
                    .bbkName(organization.getBbkName()).orgName(organization.getOrgName())
                    .summary(ExecutionManagerSummary.builder().managerCount(summary.getUserCount()).taskCount(total.getTaskCount())
                            .recommendedCustomerCount(total.getRecommendedCustomerCount()).contactRate(total.getContactRate()).build())
                    .rows(rows).build();
        } finally {
            organizationQuery.cancel(true);
            if (optionsQuery != null) {
                optionsQuery.cancel(true);
            }
        }
    }

    private ExecutionManagerRow managerRow(ReportAggregate group, List<ExecutionSkillOption> skills) {
        ReportRelation first = group.getRelation();
        ExecutionMetricsResponse metrics = response(group.getMetrics());
        return ExecutionManagerRow.builder().bbkId(first.getBbkId()).bbkName(first.getBbkName()).orgId(first.getOrgId())
                .orgName(first.getOrgName()).sapId(first.getSapId()).userName(first.getUserName()).level(first.getLevel()).skills(skills)
                .taskCount(metrics.getTaskCount())
                .recommendedCustomerCount(metrics.getRecommendedCustomerCount())
                .viewCustomerCount(metrics.getViewCustomerCount())
                .insightCustomerCount(metrics.getInsightCustomerCount())
                .callCustomerCount(metrics.getCallCustomerCount())
                .contactCustomerCount(metrics.getContactCustomerCount())
                .viewRate(metrics.getViewRate()).insightRate(metrics.getInsightRate()).callRate(metrics.getCallRate())
                .contactRate(metrics.getContactRate()).build();
    }

    @Override
    public ExecutionSkillDetailsResponse skills(ExecutionDetailsRequest request) {
        ReportQuery scopedQuery = scoped(request);
        Future<ReportOrganization> organizationQuery = queryExecutor.submit(
                () -> data.findOrganization(scopedQuery));
        try {
            Map<ReportDimension, List<ReportAggregate>> dimensionData = data.aggregateDimensions(scopedQuery,
                    Lists.newArrayList(ReportDimension.TOTAL, ReportDimension.SKILL), false);
            ReportOrganization organization = queryExecutor.await(organizationQuery);
            List<ReportAggregate> totals = dimensionData.get(ReportDimension.TOTAL);
            ReportStatistics summary = (totals.isEmpty() ? emptyMetrics() : totals.get(0).getMetrics()).getStatistics();
            List<ReportAggregate> groups = dimensionData.get(ReportDimension.SKILL);
            List<ExecutionSkillRow> rows = Lists.newArrayList();
            for (ReportAggregate group : groups) {
                rows.add(skillRow(group));
            }
            rows.sort(Comparator.comparingLong(ExecutionSkillRow::getTaskCount).reversed().thenComparing(ExecutionSkillRow::getSkillId));
            return ExecutionSkillDetailsResponse.builder().bbkId(request.getScopeBbkId()).orgId(request.getScopeOrgId())
                    .bbkName(organization.getBbkName()).orgName(organization.getOrgName())
                    .summary(ExecutionSkillSummary.builder().skillCount(summary.getSkillCount()).managerCount(summary.getUserCount())
                            .taskCount(summary.getTaskCount())
                            .planCount(summary.getPlanCount()).build())
                    .rows(rows).build();
        } finally {
            organizationQuery.cancel(true);
        }
    }

    private ExecutionSkillRow skillRow(ReportAggregate group) {
        ReportRelation first = group.getRelation();
        ReportStatistics summary = group.getMetrics().getStatistics();
        ExecutionMetricsResponse metrics = response(group.getMetrics());
        return ExecutionSkillRow.builder().bbkId(first.getBbkId()).bbkName(first.getBbkName()).orgId(first.getOrgId())
                .orgName(first.getOrgName()).skillId(first.getSkillId()).skillName(first.getSkillName())
                .managerCount(summary.getUserCount()).taskCount(summary.getTaskCount())
                .recommendedCustomerCount(metrics.getRecommendedCustomerCount())
                .viewCustomerCount(metrics.getViewCustomerCount()).insightCustomerCount(metrics.getInsightCustomerCount())
                .callCustomerCount(metrics.getCallCustomerCount()).contactCustomerCount(metrics.getContactCustomerCount())
                .viewRate(metrics.getViewRate()).insightRate(metrics.getInsightRate()).callRate(metrics.getCallRate())
                .contactRate(metrics.getContactRate()).planCount(summary.getPlanCount()).build();
    }
}
