package com.cmbchina.adapter.report.web;
import com.cmbchina.application.report.api.ExecutionReportApplicationService;
import com.cmbchina.application.report.api.dto.ExecutionTrendResponse;
import com.cmbchina.application.report.api.dto.ExecutionBranchesRequest;
import com.cmbchina.application.report.api.dto.ExecutionBranchesResponse;
import com.cmbchina.application.report.api.dto.ExecutionDetailsRequest;
import com.cmbchina.application.report.api.dto.ExecutionManagerDetailsResponse;
import com.cmbchina.application.report.api.dto.ExecutionOverviewResponse;
import com.cmbchina.application.report.api.dto.ExecutionSkillDetailsResponse;
import com.cmbchina.application.report.api.dto.ExecutionExportResponse;
import com.cmbchina.application.api.dto.Result;
import com.cmbchina.application.report.api.ReportApplicationService;
import com.cmbchina.application.report.api.dto.ReportFilterRequest;
import com.cmbchina.application.report.api.dto.ReportFiltersResponse;
import com.cmbchina.application.report.api.dto.ReportSummaryRequest;
import com.cmbchina.application.report.api.dto.ReportSummaryResponse;
import javax.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
/** 报表只读接口。 */
@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {
    @Autowired
    private com.cmbchina.application.report.api.ContactTraceApplicationService contactTrace;

    @Autowired
    private ReportApplicationService service;

    @Autowired
    private ExecutionReportApplicationService execution;

    /** 独立读取范围配置，统计查询失败时仍可调整范围。 */
    @PostMapping("/contact-trace/scopes")
    public Result<java.util.List<com.cmbchina.application.report.api.dto.ContactTraceScopeResponse>> contactTraceScopes() {
        return Result.success(contactTrace.scopes());
    }

    /** 按真实接触日期追踪技能覆盖及点击关联。 */
    @PostMapping("/contact-trace")
    public Result<com.cmbchina.application.report.api.dto.ContactTraceResponse> contactTrace(
            @Valid @RequestBody com.cmbchina.application.report.api.dto.ContactTraceRequest request) {
        return Result.success(contactTrace.trace(request));
    }

    /** 获取所选日期区间的执行走势。 */
    @PostMapping("/execution-trend")
    public Result<ExecutionTrendResponse> executionTrend(@Valid @RequestBody ReportSummaryRequest request) {
        return Result.success(execution.trend(request));
    }

    /** 获取执行链路概览。 */
    @PostMapping("/execution-overview")
    public Result<ExecutionOverviewResponse> executionOverview(@Valid @RequestBody ReportSummaryRequest request) {
        return Result.success(execution.overview(request));
    }

    /** 获取支行执行明细。 */
    @PostMapping("/execution-branches")
    public Result<ExecutionBranchesResponse> executionBranches(@Valid @RequestBody ExecutionBranchesRequest request) {
        return Result.success(execution.branches(request));
    }

    /** 获取支行客户经理执行明细。 */
    @PostMapping("/execution-branches/managers")
    public Result<ExecutionManagerDetailsResponse> executionManagers(@Valid @RequestBody ExecutionDetailsRequest request) {
        return Result.success(execution.managers(request));
    }

    /** 获取支行技能执行明细。 */
    @PostMapping("/execution-branches/skills")
    public Result<ExecutionSkillDetailsResponse> executionSkills(@Valid @RequestBody ExecutionDetailsRequest request) {
        return Result.success(execution.skills(request));
    }

    /** 批量获取执行视角 Excel 导出数据。 */
    @PostMapping("/execution-export")
    public Result<ExecutionExportResponse> executionExport(@Valid @RequestBody ReportSummaryRequest request) {
        return Result.success(execution.export(request));
    }

    /** 获取检索选项。 */
    @PostMapping("/filters")
    public Result<ReportFiltersResponse> filters(@Valid @RequestBody ReportFilterRequest request) {
        return Result.success(service.filters(request));
    }

    /** 获取顶部统计指标。 */
    @PostMapping("/summary")
    public Result<ReportSummaryResponse> summary(@Valid @RequestBody ReportSummaryRequest request) {
        return Result.success(service.summary(request));
    }
}
