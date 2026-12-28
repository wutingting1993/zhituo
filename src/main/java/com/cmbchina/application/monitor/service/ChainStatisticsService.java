package com.cmbchina.application.monitor.service;

import com.cmbchina.application.monitor.api.ChainStatisticsApplicationService;
import com.cmbchina.application.monitor.api.dto.ChainStatisticsRequest;
import com.cmbchina.application.monitor.api.dto.ChainStatisticsResponse;
import com.cmbchina.application.monitor.api.dto.ChainStatisticsResponse.Coverage;
import com.cmbchina.application.monitor.api.dto.ChainStatisticsResponse.Expert;
import com.cmbchina.application.monitor.api.dto.ChainStatisticsResponse.Metrics;
import com.cmbchina.application.monitor.api.dto.ChainStatisticsResponse.Point;
import com.cmbchina.domain.monitor.model.ChainAggregate;
import com.cmbchina.domain.monitor.model.ExpertDirectory;
import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.cmbchina.domain.monitor.support.ChainStatisticsSupport;
import com.cmbchina.domain.monitor.support.ExpertDirectorySupport;
import com.cmbchina.domain.monitor.support.MonitorTraceSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** 按请求发起时间读取统计，并为专家及配置接口补齐名称。 */
@Service
public class ChainStatisticsService implements ChainStatisticsApplicationService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS").withResolverStyle(ResolverStyle.STRICT);

    @Autowired(required = false)
    private ChainStatisticsSupport support;
    @Autowired(required = false)
    private MonitorTraceSupport names;
    @Autowired
    private ExpertDirectorySupport expertDirectory;

    @Override
    public ChainStatisticsResponse statistics(ChainStatisticsRequest request) {
        validate(request);
        try {
            ExpertDirectory directory = expertDirectory.load();
            List<ChainAggregate> rows = support == null
                    ? Collections.emptyList()
                    : support.aggregate(request.getStartTime(), request.getEndTime(), request.getExpertId());
            Map<String, List<ChainAggregate>> groups = rows.stream().collect(Collectors.groupingBy(ChainAggregate::getCategory));
            return assemble(groups, directory);
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    /** 与批量筛选的日期窗口一致，结束时间可取明日零点。 */
    static boolean withinMonitorDates(LocalDateTime start, LocalDateTime end) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        return !start.isBefore(today.minusMonths(6).atStartOfDay()) && !end.isAfter(today.plusDays(1).atStartOfDay());
    }

    private void validate(ChainStatisticsRequest request) {
        try {
            LocalDateTime start = LocalDateTime.parse(request.getStartTime(), TIME);
            LocalDateTime end = LocalDateTime.parse(request.getEndTime(), TIME);
            if (!end.isAfter(start) || !withinMonitorDates(start, end)) {
                throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "请选择最近六个月内的有效日期范围", null);
            }
        } catch (DateTimeParseException error) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "时间格式应为 yyyy-MM-dd HH:mm:ss.SSS", error);
        }
    }

    private ChainStatisticsResponse assemble(Map<String, List<ChainAggregate>> groups, ExpertDirectory directory) {
        List<ChainAggregate> experts = groups.getOrDefault("expert", Collections.emptyList());
        List<ChainAggregate> interfaces = groups.getOrDefault("interface", Collections.emptyList());
        Set<String> ids = interfaces.stream().map(ChainAggregate::getInterfaceId).collect(Collectors.toSet());
        Map<String, NamedId> labels = ids.isEmpty() ? Collections.emptyMap() : names.findInterfaces(ids);
        Map<String, List<Coverage>> perExpert = Maps.newHashMap();
        for (ChainAggregate row : groups.getOrDefault("expertInterface", Collections.emptyList())) {
            perExpert.computeIfAbsent(row.getGroupKey(), key -> Lists.newArrayList()).add(coverage(row, labels));
        }
        Metrics summary = groups.getOrDefault("summary", Collections.emptyList()).stream().findFirst().map(this::metrics)
                .orElseGet(() -> Metrics.builder().build());
        List<Point> trend = groups.getOrDefault("minute", Collections.emptyList()).stream().sorted(Comparator.comparing(ChainAggregate::getGroupKey))
                .map(row -> Point.builder().minute(row.getGroupKey()).p90Millis(row.getP90Millis()).metrics(metrics(row)).build())
                .collect(Collectors.toList());
        return ChainStatisticsResponse.builder().summary(summary).trend(ImmutableList.copyOf(trend))
                .interfaces(interfaces.stream().map(row -> coverage(row, labels)).collect(ImmutableList.toImmutableList()))
                .experts(expertRows(experts, perExpert, directory)).build();
    }

    private List<Expert> expertRows(List<ChainAggregate> rows, Map<String, List<Coverage>> perExpert, ExpertDirectory directory) {
        Set<String> ids = rows.stream().map(ChainAggregate::getGroupKey).filter(id -> !id.isEmpty()).collect(Collectors.toSet());
        Map<String, NamedId> labels = directory.find(ids);
        ImmutableList.Builder<Expert> result = ImmutableList.builder();
        for (ChainAggregate row : rows) {
            String id = row.getGroupKey();
            result.add(Expert.builder().expertId(id).expertName(id.isEmpty() ? "未归属" : label(id, labels)).p90Millis(row.getP90Millis())
                    .metrics(metrics(row)).interfaces(ImmutableList.copyOf(perExpert.getOrDefault(id, Collections.emptyList()))).build());
        }
        return result.build();
    }

    private Coverage coverage(ChainAggregate row, Map<String, NamedId> labels) {
        return Coverage.builder().interfaceId(row.getInterfaceId()).interfaceName(label(row.getInterfaceId(), labels)).chainCount(row.getTotal())
                .build();
    }

    private String label(String id, Map<String, NamedId> labels) {
        NamedId label = labels.get(id);
        return label == null || label.getName() == null ? id : label.getName();
    }

    private Metrics metrics(ChainAggregate row) {
        return Metrics.builder().total(row.getTotal()).success(row.getSuccess()).failure(row.getFailure()).cancelled(row.getCancelled())
                .pending(row.getPending()).unknown(row.getUnknownCount()).elapsedSamples(row.getElapsedSamples()).avgMillis(row.getAvgMillis())
                .p95Millis(row.getP95Millis()).build();
    }
}
