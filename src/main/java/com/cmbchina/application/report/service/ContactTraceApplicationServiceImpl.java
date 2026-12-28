package com.cmbchina.application.report.service;

import com.cmbchina.application.report.api.ContactTraceApplicationService;
import com.cmbchina.application.report.api.dto.ContactTraceCategoryResponse;
import com.cmbchina.application.report.api.dto.ContactTraceRequest;
import com.cmbchina.application.report.api.dto.ContactTraceResponse;
import com.cmbchina.application.report.api.dto.ContactTraceScopeResponse;
import com.cmbchina.domain.report.support.ContactTraceAccumulator;
import java.util.List;
import com.cmbchina.domain.report.model.ContactTraceStatistics;
import com.cmbchina.domain.report.model.ReportQuery;
import com.cmbchina.domain.report.support.ContactTraceDataSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import java.time.temporal.ChronoUnit;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** 校验接触日期并组织卡片展示结果。 */
@Service
public class ContactTraceApplicationServiceImpl implements ContactTraceApplicationService {
    private static final int MAX_DAYS = 366;
    @Autowired
    private ContactTraceDataSupport data;

    @Override
    public List<ContactTraceScopeResponse> scopes() {
        return data.skillGroups().entrySet().stream()
                .map(entry -> ContactTraceScopeResponse.builder().category(entry.getKey()).categoryName("1".equals(entry.getKey()) ? "保险" : "客群提升")
                        .groupName("1".equals(entry.getKey()) ? "保险领域专家" : "客群提升领域专家")
                        .configured(ContactTraceAccumulator.configured(entry.getValue())).skillIds(entry.getValue()).build())
                .collect(Collectors.toList());
    }

    @Override
    public ContactTraceResponse trace(ContactTraceRequest request) {
        long days = ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate());
        if (days < 0 || days >= MAX_DAYS) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "接触日期范围须为1至366天，且开始日期不能晚于结束日期", null);
        }
        ContactTraceStatistics result = data.trace(ReportQuery.builder().startDate(request.getStartDate()).endDate(request.getEndDate())
                .bbkId(optional(request.getBbkId())).orgId(optional(request.getOrgId())).level(optional(request.getLevel()))
                .insuranceSkillIds(request.getInsuranceSkillIds()).customerUpgradeSkillIds(request.getCustomerUpgradeSkillIds()).build());
        return ContactTraceResponse.builder().totalCustomerCount(result.getTotalCustomerCount())
                .unclassifiedCustomerCount(result.getUnclassifiedCustomerCount())
                .categories(result.getCategories().stream()
                        .map(category -> ContactTraceCategoryResponse.builder().category(category.getCategory())
                                .categoryName("1".equals(category.getCategory()) ? "保险" : "客群提升")
                                .groupName("1".equals(category.getCategory()) ? "保险领域专家" : "客群提升领域专家")
                                .contactCustomerCount(category.getContactCustomerCount()).configured(category.isConfigured())
                                .skillIds(category.getSkillIds()).clickedCustomerCount(category.getClickedCustomerCount())
                                .coveredWithoutClickCustomerCount(category.getCoveredWithoutClickCustomerCount())
                                .uncoveredCustomerCount(category.getUncoveredCustomerCount()).build())
                        .collect(Collectors.toList()))
                .build();
    }

    private String optional(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
