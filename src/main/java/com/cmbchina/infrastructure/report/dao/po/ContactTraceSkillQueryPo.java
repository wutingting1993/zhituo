package com.cmbchina.infrastructure.report.dao.po;

import com.google.common.collect.Lists;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

/** 当日两组技能证据的查询范围，不携带接触客户长列表。 */
@Getter
@Builder
public class ContactTraceSkillQueryPo {
    private LocalDate day;
    private List<String> skillIds;
    private List<String> groupOneSkillIds;
    private List<String> groupTwoSkillIds;
    private List<String> managerIds;
    private int limit;

    /** 返回合并技能范围快照。 */
    public List<String> getSkillIds() {
        return Collections.unmodifiableList(Lists.newArrayList(skillIds));
    }

    /** 返回保险技能范围快照。 */
    public List<String> getGroupOneSkillIds() {
        return Collections.unmodifiableList(Lists.newArrayList(groupOneSkillIds));
    }

    /** 返回客群提升技能范围快照。 */
    public List<String> getGroupTwoSkillIds() {
        return Collections.unmodifiableList(Lists.newArrayList(groupTwoSkillIds));
    }

    /** 返回当天相关客户经理快照。 */
    public List<String> getManagerIds() {
        return Collections.unmodifiableList(Lists.newArrayList(managerIds));
    }
}
