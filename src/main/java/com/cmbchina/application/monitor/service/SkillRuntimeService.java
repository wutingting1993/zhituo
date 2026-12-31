package com.cmbchina.application.monitor.service;

import com.cmbchina.application.monitor.api.SkillRuntimeApplicationService;
import com.cmbchina.application.monitor.api.dto.RuntimeRefreshRequest;
import com.cmbchina.application.monitor.api.dto.SkillRuntimeRequest;
import com.cmbchina.application.monitor.api.dto.SkillRuntimeRow;
import com.cmbchina.domain.monitor.model.ExpertDirectory;
import com.cmbchina.domain.monitor.model.RuntimeAggregate;
import com.cmbchina.domain.monitor.model.RuntimeFilter;
import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.cmbchina.domain.monitor.support.ExpertDirectorySupport;
import com.cmbchina.domain.monitor.support.RuntimeRefreshSupport;
import com.cmbchina.domain.monitor.support.SkillRuntimeSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.cmbchina.infrastructure.common.util.BbkUtil;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** 校验统计窗口并批量补齐当前页专家名称。 */
@Service
public class SkillRuntimeService implements SkillRuntimeApplicationService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS").withResolverStyle(ResolverStyle.STRICT);
    @Autowired(required = false)
    private SkillRuntimeSupport support;
    @Autowired(required = false)
    private RuntimeRefreshSupport refreshSupport;
    @Autowired
    private ExpertDirectorySupport expertDirectory;

    @Override
    public String refresh(RuntimeRefreshRequest request) {
        if (refreshSupport == null) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR);
        }
        try {
            if (request == null || (request.getStartTime() == null && request.getEndTime() == null)) {
                return TIME.format(refreshSupport.refresh(null, null));
            }
            if (!StringUtils.hasText(request.getStartTime()) || !StringUtils.hasText(request.getEndTime())) {
                throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "补算需同时指定开始和结束时间", null);
            }
            LocalDateTime start = LocalDateTime.parse(request.getStartTime(), TIME);
            LocalDateTime end = LocalDateTime.parse(request.getEndTime(), TIME);
            validateReplay(start, end);
            return TIME.format(refreshSupport.refresh(start, end));
        } catch (DateTimeParseException error) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "时间格式应为 yyyy-MM-dd HH:mm:ss.SSS", error);
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    private void validateReplay(LocalDateTime start, LocalDateTime end) {
        if (!start.isBefore(end)) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "补算开始时间必须早于结束时间", null);
        }
        if (start.getYear() < 1970 || end.isAfter(LocalDate.now(ZoneId.of("Asia/Shanghai")).plusDays(1).atStartOfDay())) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "补算范围须在1970年起至明日零点之间", null);
        }
    }

    @Override
    public List<SkillRuntimeRow> statistics(SkillRuntimeRequest request) {
        validateTimeRange(request);
        validateScope(request);
        if (support == null) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR);
        }
        try {
            ExpertDirectory directory = expertDirectory.load();
            List<RuntimeAggregate> rows = support.query(filter(request, directory));
            Set<String> ids = rows.stream().map(RuntimeAggregate::getAgentId).filter(id -> id != null && !id.isEmpty()).collect(Collectors.toSet());
            Map<String, NamedId> labels = directory.find(ids);
            return rows.stream().map(item -> row(item, labels.get(item.getAgentId()))).collect(Collectors.toList());
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    private void validateTimeRange(SkillRuntimeRequest request) {
        try {
            LocalDateTime start = LocalDateTime.parse(request.getStartTime(), TIME);
            LocalDateTime end = LocalDateTime.parse(request.getEndTime(), TIME);
            if (!end.isAfter(start) || !ChainStatisticsService.withinMonitorDates(start, end)) {
                throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "请选择最近六个月内的有效日期范围", null);
            }
        } catch (DateTimeParseException error) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "时间格式应为 yyyy-MM-dd HH:mm:ss.SSS", error);
        }
    }

    private void validateScope(SkillRuntimeRequest request) {
        if (!Arrays.asList(10, 20, 50, 100).contains(request.getPageSize())) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "每页条数仅支持 10、20、50、100", null);
        }
        boolean detail = "DETAIL".equals(request.getView());
        if ((detail || "ROUND".equals(request.getView()))
                && (!StringUtils.hasText(request.getAgentId()) || !StringUtils.hasText(request.getTraceId()))) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "展开主任务时需要专家和链路标识", null);
        }
        if (detail && (!StringUtils.hasText(request.getBatchId()) || !StringUtils.hasText(request.getSapId()))) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "展开模块时需要批次和客户经理工号", null);
        }
    }

    private RuntimeFilter filter(SkillRuntimeRequest request, ExpertDirectory directory) {
        return RuntimeFilter.builder().startTime(request.getStartTime()).endTime(request.getEndTime()).view(request.getView())
                .catalogIds(directory.getNames().keySet()).agentId(request.getAgentId()).traceId(request.getTraceId()).batchId(request.getBatchId())
                .sapId(request.getSapId()).bbkIds(BbkUtil.branchIds(request.getBbkId())).taskType(request.getTaskType()).status(request.getStatus())
                .pageSize(request.getPageSize()).offset((request.getPage() - 1L) * request.getPageSize()).build();
    }

    private SkillRuntimeRow row(RuntimeAggregate item, NamedId name) {
        return SkillRuntimeRow.builder().agentName(name == null || name.getName() == null ? item.getAgentId() : name.getName())
                .bbkName(item.getBbkId() == null ? null : BbkUtil.getBbkName(item.getBbkId())).category(item.getCategory()).label(item.getLabel())
                .agentId(item.getAgentId()).traceId(item.getTraceId()).batchId(item.getBatchId()).sapId(item.getSapId()).bbkId(item.getBbkId())
                .taskType(item.getTaskType()).status(item.getStatus()).attempt(item.getAttempt()).parent(item.getParent()).started(item.getStarted())
                .ended(item.getEnded()).reason(item.getReason()).chains(item.getChains()).managers(item.getManagers()).branches(item.getBranches())
                .requests(item.getRequests()).lists(item.getLists()).plans(item.getPlans()).hits(item.getHits()).modules(item.getModules())
                .moduleHits(item.getModuleHits()).inputTokens(item.getInputTokens()).outputTokens(item.getOutputTokens()).samples(item.getSamples())
                .tokenSamples(item.getTokenSamples()).tokenCoveredRuns(item.getTokenCoveredRuns()).avgMs(item.getAvgMs())
                .elapsedMs(item.getElapsedMs()).p90Ms(item.getP90Ms()).p95Ms(item.getP95Ms()).listP90Ms(item.getListP90Ms())
                .listP95Ms(item.getListP95Ms()).planP90Ms(item.getPlanP90Ms()).planP95Ms(item.getPlanP95Ms())
                .moduleTotalP90Ms(item.getModuleTotalP90Ms()).moduleTotalP95Ms(item.getModuleTotalP95Ms()).build();
    }
}
