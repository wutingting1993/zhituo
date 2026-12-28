package com.cmbchina.domain.report.model;

import java.util.Collections;
import java.util.List;
import com.google.common.collect.Lists;
import lombok.Builder;
import lombok.Getter;

/** 一个备注分类及对应技能组的周期去重结果。 */
@Getter
@Builder
public class ContactTraceCategory {
    private String category;
    private long contactCustomerCount;
    private boolean configured;
    private List<String> skillIds;
    private Long clickedCustomerCount;
    private Long coveredWithoutClickCustomerCount;
    private Long uncoveredCustomerCount;

    /** 返回组内技能编号的只读快照。 */
    public List<String> getSkillIds() {
        return Collections.unmodifiableList(Lists.newArrayList(skillIds));
    }
}
