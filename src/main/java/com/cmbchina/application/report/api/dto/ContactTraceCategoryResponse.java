package com.cmbchina.application.report.api.dto;

import java.util.Collections;
import java.util.List;
import com.google.common.collect.Lists;
import lombok.Builder;
import lombok.Getter;

/** 备注分类及对应技能组展示数据。 */
@Getter
@Builder
public class ContactTraceCategoryResponse {
    private String category;
    private String categoryName;
    private String groupName;
    private long contactCustomerCount;
    private boolean configured;
    private List<String> skillIds;
    private Long clickedCustomerCount;
    private Long coveredWithoutClickCustomerCount;
    private Long uncoveredCustomerCount;

    /** 返回技能编号的只读快照。 */
    public List<String> getSkillIds() {
        return Collections.unmodifiableList(Lists.newArrayList(skillIds));
    }
}
