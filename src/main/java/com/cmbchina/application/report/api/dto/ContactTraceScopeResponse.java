package com.cmbchina.application.report.api.dto;

import java.util.List;
import java.util.Collections;
import com.google.common.collect.Lists;
import lombok.Builder;
import lombok.Getter;

/** 独立于统计查询的领域专家范围。 */
@Getter
@Builder
public class ContactTraceScopeResponse {
    private String category;
    private String categoryName;
    private String groupName;
    private boolean configured;
    private List<String> skillIds;

    /** 返回配置顺序不变的只读编号快照。 */
    public List<String> getSkillIds() {
        return Collections.unmodifiableList(Lists.newArrayList(skillIds));
    }
}
