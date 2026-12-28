package com.cmbchina.application.report.api.dto;

import java.util.Collections;
import java.util.List;
import com.google.common.collect.Lists;
import lombok.Builder;
import lombok.Getter;

/** 真实接触链路接口响应。 */
@Getter
@Builder
public class ContactTraceResponse {
    private long totalCustomerCount;
    private long unclassifiedCustomerCount;
    private List<ContactTraceCategoryResponse> categories;

    /** 返回分类的只读快照。 */
    public List<ContactTraceCategoryResponse> getCategories() {
        return Collections.unmodifiableList(Lists.newArrayList(categories));
    }
}
