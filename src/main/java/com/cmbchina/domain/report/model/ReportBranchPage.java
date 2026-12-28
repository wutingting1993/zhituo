package com.cmbchina.domain.report.model;

import com.google.common.collect.Lists;
import java.util.Collections;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

/** 支行统计分页结果。 */
@Getter
@Builder
public class ReportBranchPage {
    private long total;
    @Builder.Default
    private List<ReportAggregate> rows = Lists.newArrayList();
    @Builder.Default
    private List<ReportAggregate> topRows = Lists.newArrayList();
    @Builder.Default
    private List<ReportAggregate> bottomRows = Lists.newArrayList();

    /** 返回集合快照。 */
    public List<ReportAggregate> getRows() {
        return Collections.unmodifiableList(Lists.newArrayList(rows));
    }

    /** 返回查看率高榜快照。 */
    public List<ReportAggregate> getTopRows() {
        return Collections.unmodifiableList(Lists.newArrayList(topRows));
    }

    /** 返回查看率低榜快照。 */
    public List<ReportAggregate> getBottomRows() {
        return Collections.unmodifiableList(Lists.newArrayList(bottomRows));
    }
}
