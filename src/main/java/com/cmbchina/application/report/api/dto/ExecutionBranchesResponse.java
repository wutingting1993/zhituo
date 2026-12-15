package com.cmbchina.application.report.api.dto;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.Collections;
import com.google.common.collect.Lists;
/** 支行执行列表。 */
@Getter
@Setter
@Builder
public class ExecutionBranchesResponse {
    private long total;
    private int pageNo;
    private int pageSize;
    @Builder.Default
    private List<ExecutionBranchRow> rows = Lists.newArrayList();
    @Builder.Default
    private List<ExecutionBranchRow> topRows = Lists.newArrayList();
    @Builder.Default
    private List<ExecutionBranchRow> bottomRows = Lists.newArrayList();
    /** 返回集合快照。 */
    public List<ExecutionBranchRow> getRows() {
        return Collections.unmodifiableList(Lists.newArrayList(rows));
    }

    /** 返回查看率高榜快照。 */
    public List<ExecutionBranchRow> getTopRows() {
        return Collections.unmodifiableList(Lists.newArrayList(topRows));
    }

    /** 返回查看率低榜快照。 */
    public List<ExecutionBranchRow> getBottomRows() {
        return Collections.unmodifiableList(Lists.newArrayList(bottomRows));
    }

}
