package com.cmbchina.application.report.api.dto;

import com.google.common.collect.Lists;
import java.util.Collections;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

/** 按完整统计范围返回的支行查看率高低榜。 */
@Getter
@Builder
public class ExecutionBranchRankingsResponse {
    @Builder.Default
    private List<ExecutionBranchRow> topRows = Lists.newArrayList();
    @Builder.Default
    private List<ExecutionBranchRow> bottomRows = Lists.newArrayList();

    /** 返回高榜集合快照。 */
    public List<ExecutionBranchRow> getTopRows() {
        return Collections.unmodifiableList(Lists.newArrayList(topRows));
    }

    /** 返回低榜集合快照。 */
    public List<ExecutionBranchRow> getBottomRows() {
        return Collections.unmodifiableList(Lists.newArrayList(bottomRows));
    }
}
