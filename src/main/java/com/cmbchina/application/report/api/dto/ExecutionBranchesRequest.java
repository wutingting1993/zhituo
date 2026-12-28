package com.cmbchina.application.report.api.dto;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Min;
import javax.validation.constraints.Max;

/** 支行执行列表筛选与排序。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExecutionBranchesRequest {
    @Valid
    @NotNull(message = "检索条件不能为空")
    private ReportSummaryRequest filters;
    private String sortKey;
    private String sortDir;
    @Min(value = 1, message = "页码必须大于0")
    private Integer pageNo;
    @Min(value = 1, message = "每页条数必须大于0")
    @Max(value = 200, message = "每页条数不能超过200")
    private Integer pageSize;
    private boolean includeRankings;

    /** 默认从第一页开始。 */
    public Integer getPageNo() {
        return pageNo == null ? 1 : pageNo;
    }

    /** 默认每页20条。 */
    public Integer getPageSize() {
        return pageSize == null ? 20 : pageSize;
    }

    /** 空字符串与未传参数保持一致。 */
    public String getSortKey() {
        return sortKey != null && sortKey.isEmpty() ? null : sortKey;
    }

    /** 空字符串与未传参数保持一致。 */
    public String getSortDir() {
        return sortDir != null && sortDir.isEmpty() ? null : sortDir;
    }
}
