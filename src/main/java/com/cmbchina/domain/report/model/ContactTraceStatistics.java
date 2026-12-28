package com.cmbchina.domain.report.model;

import java.util.Collections;
import java.util.List;
import com.google.common.collect.Lists;
import lombok.Builder;
import lombok.Getter;

/** 真实接触周期统计。 */
@Getter
@Builder
public class ContactTraceStatistics {
    private long totalCustomerCount;
    private long unclassifiedCustomerCount;
    private List<ContactTraceCategory> categories;

    /** 返回分类结果快照。 */
    public List<ContactTraceCategory> getCategories() {
        return Collections.unmodifiableList(Lists.newArrayList(categories));
    }
}
