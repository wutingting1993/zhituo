package com.cmbchina.application.report.service;
import com.cmbchina.application.report.api.ReportApplicationService;
import com.cmbchina.application.report.api.dto.ReportFilterRequest;
import com.cmbchina.application.report.api.dto.ReportFiltersResponse;
import com.cmbchina.application.report.api.dto.ReportSummaryRequest;
import com.cmbchina.application.report.api.dto.ReportSummaryResponse;
import com.cmbchina.application.report.api.dto.ReportOption;
import com.cmbchina.application.report.api.dto.ReportBranchOption;
import com.cmbchina.application.report.api.dto.MostUsedSkillResponse;
import com.cmbchina.domain.report.model.ReportQuery;
import com.cmbchina.domain.report.model.ReportStatistics;
import com.cmbchina.domain.report.model.MostUsedSkill;
import com.cmbchina.domain.report.support.ReportDataSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
/** 报表过滤、统计及机构基准用例。 */
@Service
public class ReportApplicationServiceImpl implements ReportApplicationService {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    @Autowired
    private ReportDataSupport data;

    @Override
    public ReportFiltersResponse filters(ReportFilterRequest request) {
        Map<String, ReportBranchOption> branches = Maps.newTreeMap();
        Map<String, List<ReportOption>> children = Maps.newHashMap();
        for (com.cmbchina.domain.report.model.ReportOrganization organization : data.findFilterOrganizations()) {
            List<ReportOption> subBranches = children.computeIfAbsent(organization.getBbkId(), ignored -> Lists.newArrayList());
            branches.putIfAbsent(organization.getBbkId(),
                    ReportBranchOption.builder().id(organization.getBbkId()).name(organization.getBbkName()).subBranches(subBranches).build());
            if (organization.getOrgId() != null && !organization.getOrgId().isEmpty()) {
                subBranches.add(ReportOption.builder().id(organization.getOrgId()).name(organization.getOrgName()).build());
            }
        }
        return ReportFiltersResponse.builder().branches(Lists.newArrayList(branches.values()))
                .skills(data.findFilterSkills(request.getBbkId(), request.getOrgId()).stream()
                        .map(skill -> ReportOption.builder().id(skill.getId()).name(skill.getName()).build()).collect(Collectors.toList()))
                .levels(data.findFilterLevels()).build();
    }

    @Override
    public ReportSummaryResponse summary(ReportSummaryRequest request) {
        if (request.getStartDate().isAfter(request.getEndDate())) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "开始日期不能晚于结束日期", null);
        }
        if (request.getSkillIds().size() > 1) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "技能筛选仅支持单选", null);
        }
        ReportQuery query = ReportQuery.builder().bbkId(request.getBbkId()).orgId(request.getOrgId()).level(request.getLevel())
                .skillIds(request.getSkillIds()).startDate(request.getStartDate()).endDate(request.getEndDate()).build();
        return response(data.summarize(query));
    }

    private ReportSummaryResponse response(ReportStatistics current) {
        MostUsedSkill skill = current.getMostUsedSkill();
        MostUsedSkillResponse mostUsed = skill == null
                ? null
                : MostUsedSkillResponse.builder().id(skill.getId()).name(skill.getName()).userCount(skill.getUserCount()).build();
        return ReportSummaryResponse.builder().planCount(current.getPlanCount()).skillCount(current.getSkillCount()).taskCount(current.getTaskCount())
                .scheduledTaskCount(current.getScheduledTaskCount()).executedTaskCount(current.getExecutedTaskCount())
                .pendingTaskCount(current.getPendingTaskCount()).failedTaskCount(current.getFailedTaskCount())
                .recommendedCustomerCount(current.getRecommendedCustomerCount()).coveredSubBranchCount(current.getCoveredSubBranchCount())
                .mostUsedSkill(mostUsed).averageTaskCount(average(current.getTaskCount(), current.getUserCount()))
                .averageRecommendedCustomerCount(average(current.getRecommendedCustomerCount(), current.getUserCount()))
                .viewRate(rate(current.getViewedCustomerCount(), current.getRecommendedCustomerCount()))
                .contactRate(rate(current.getContactedCustomerCount(), current.getRecommendedCustomerCount()))
                .benchmarkViewRate(null).benchmarkContactRate(null).viewRateDifference(null).contactRateDifference(null)
                .build();
    }

    private Long average(long count, long users) {
        return users == 0 ? null : BigDecimal.valueOf(count).divide(BigDecimal.valueOf(users), 0, RoundingMode.HALF_UP).longValueExact();
    }

    private BigDecimal rate(long count, long customers) {
        return customers == 0 ? null : BigDecimal.valueOf(count).multiply(HUNDRED).divide(BigDecimal.valueOf(customers), 2, RoundingMode.HALF_UP);
    }

}
