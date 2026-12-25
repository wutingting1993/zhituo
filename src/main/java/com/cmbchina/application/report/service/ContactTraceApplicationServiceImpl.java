package com.cmbchina.application.report.service;

import com.cmbchina.application.report.api.ContactTraceApplicationService;
import com.cmbchina.application.report.api.dto.ContactTraceCategoryResponse;
import com.cmbchina.application.report.api.dto.ContactTraceRequest;
import com.cmbchina.application.report.api.dto.ContactTraceResponse;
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
    public ContactTraceResponse trace(ContactTraceRequest request) {
        long days = ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate());
        if (days < 0 || days >= MAX_DAYS) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "接触日期范围须为1至366天，且开始日期不能晚于结束日期", null);
        }
        ContactTraceStatistics result = data.trace(ReportQuery.builder().startDate(request.getStartDate()).endDate(request.getEndDate())
                .bbkId(optional(request.getBbkId())).orgId(optional(request.getOrgId())).level(optional(request.getLevel())).build());
        return ContactTraceResponse.builder().totalCustomerCount(result.getTotalCustomerCount())
                .unclassifiedCustomerCount(result.getUnclassifiedCustomerCount())
                .categories(result.getCategories().stream().map(category -> ContactTraceCategoryResponse.builder().category(category.getCategory())
                        .categoryName("1".equals(category.getCategory()) ? "保险" : "客群提升")
                        .groupName("1".equals(category.getCategory()) ? "技能组一" : "技能组二").contactCustomerCount(category.getContactCustomerCount())
                        .configured(category.isConfigured()).skillIds(category.getSkillIds()).clickedCustomerCount(category.getClickedCustomerCount())
                        .coveredWithoutClickCustomerCount(category.getCoveredWithoutClickCustomerCount())
                        .uncoveredCustomerCount(category.getUncoveredCustomerCount()).build()).collect(Collectors.toList()))
                .build();
    }

    private String optional(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
