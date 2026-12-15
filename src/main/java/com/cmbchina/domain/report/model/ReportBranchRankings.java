package com.cmbchina.domain.report.model;

import com.google.common.collect.Lists;
import java.util.Collections;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

/** 全范围支行查看率高低榜。 */
@Getter
@Builder
public class ReportBranchRankings {
    @Builder.Default
    private List<ReportAggregate> topRows = Lists.newArrayList();
    @Builder.Default
    private List<ReportAggregate> bottomRows = Lists.newArrayList();

    /** 返回集合快照。 */
    public List<ReportAggregate> getTopRows() {
        return Collections.unmodifiableList(Lists.newArrayList(topRows));
    }

    /** 返回集合快照。 */
    public List<ReportAggregate> getBottomRows() {
        return Collections.unmodifiableList(Lists.newArrayList(bottomRows));
    }
}
