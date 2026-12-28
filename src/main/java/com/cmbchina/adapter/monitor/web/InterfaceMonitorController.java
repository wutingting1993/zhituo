package com.cmbchina.adapter.monitor.web;

import com.cmbchina.application.api.dto.Result;
import com.cmbchina.application.monitor.api.MonitorApplicationService;
import com.cmbchina.application.monitor.api.dto.ExpertCatalogItem;
import com.cmbchina.application.monitor.api.dto.MonitorQuery;
import com.cmbchina.application.monitor.api.dto.MonitorBatchResponse;
import com.cmbchina.application.monitor.api.dto.MonitorRefresh;
import com.cmbchina.application.monitor.api.dto.MonitorQueryResponse;
import com.cmbchina.application.monitor.api.MonitorTraceApplicationService;
import com.cmbchina.domain.monitor.model.MonitorTrace.BatchCall;
import com.cmbchina.domain.monitor.model.MonitorTrace.Cursor;
import com.cmbchina.domain.monitor.model.MonitorTrace.Detail;
import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.cmbchina.domain.monitor.model.MonitorTrace.Page;
import com.cmbchina.domain.monitor.model.MonitorTrace.Payload;
import com.cmbchina.domain.monitor.model.MonitorTrace.PayloadQuery;
import com.cmbchina.domain.monitor.model.MonitorTrace.Query;
import com.cmbchina.domain.monitor.model.MonitorTrace.SuggestionQuery;
import java.util.List;
import javax.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 提供配置接口监控的页面查询与手动更新入口。 */
@RestController
@RequestMapping("/api/v1/interface-monitor")
public class InterfaceMonitorController {
    @Autowired
    private MonitorApplicationService service;

    @Autowired
    private MonitorTraceApplicationService traceService;

    /** 查询全量业务专家，每次请求只调用一次专家列表接口。 */
    @PostMapping("/expert-catalog")
    public Result<List<ExpertCatalogItem>> expertCatalog() {
        return Result.success(service.expertCatalog());
    }

    /** 查询全局总览。 */
    @PostMapping("/overview")
    public Result<MonitorQueryResponse> overview(@Valid @RequestBody MonitorQuery request) {
        return Result.success(service.overview(request));
    }

    /** 查询接口指标列表。 */
    @PostMapping("/interfaces")
    public Result<MonitorQueryResponse> interfaces(@Valid @RequestBody MonitorQuery request) {
        return Result.success(service.interfaces(request));
    }

    /** 查询专家指标列表。 */
    @PostMapping("/experts")
    public Result<MonitorQueryResponse> experts(@Valid @RequestBody MonitorQuery request) {
        return Result.success(service.experts(request));
    }

    /** 查询当前接口的专家执行对比。 */
    @PostMapping("/expert-executions")
    public Result<MonitorQueryResponse> expertExecutions(@Valid @RequestBody MonitorQuery request) {
        return Result.success(service.expertExecutions(request));
    }

    /** 查询详情汇总。 */
    @PostMapping("/summary")
    public Result<MonitorQueryResponse> summary(@Valid @RequestBody MonitorQuery request) {
        return Result.success(service.summary(request));
    }

    /** 查询详情趋势。 */
    @PostMapping("/trend")
    public Result<MonitorQueryResponse> trend(@Valid @RequestBody MonitorQuery request) {
        return Result.success(service.trend(request));
    }

    /** 查询仅按专家和日期限定的批量请求指标。 */
    @PostMapping("/batch-metrics")
    public Result<MonitorBatchResponse> batchMetrics(@Valid @RequestBody MonitorQuery request) {
        return Result.success(service.batchMetrics(request));
    }

    /** 按筛选条件分页查询请求链路。 */
    @PostMapping("/traces/query")
    public Result<Page> traces(@RequestBody Query request) {
        return Result.success(traceService.query(request));
    }

    /** 查询请求链路筛选的专家或接口候选项。 */
    @PostMapping("/traces/suggestions")
    public Result<List<NamedId>> traceSuggestions(@RequestBody SuggestionQuery request) {
        return Result.success(traceService.suggestions(request));
    }

    /** 按链路入口查询批量调用明细。 */
    @PostMapping("/traces/batch-calls")
    public Result<List<BatchCall>> batchCalls(@Valid @RequestBody Cursor locator) {
        return Result.success(traceService.batchCalls(locator));
    }

    /** 查询一个批次的完整链路。 */
    @PostMapping("/traces/detail")
    public Result<Detail> traceDetail(@RequestBody Cursor locator) {
        return Result.success(traceService.detail(locator));
    }

    /** 按批次日期和节点查询两个方向的正文。 */
    @PostMapping("/traces/payload")
    public Result<List<Payload>> tracePayload(@RequestBody PayloadQuery query) {
        return Result.success(traceService.payloads(query));
    }

    /** 提交后台离线更新任务，成功响应表示任务已接收。 */
    @PostMapping("/refresh")
    public Result<Void> refresh(@Valid @RequestBody MonitorRefresh request) {
        service.refresh(request);
        return Result.success(null);
    }
}
