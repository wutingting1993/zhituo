package com.cmbchina.application.monitor.service;

import com.cmbchina.application.monitor.api.MonitorTraceApplicationService;
import com.cmbchina.domain.monitor.model.MonitorTrace.Batch;
import com.cmbchina.domain.monitor.model.MonitorTrace.Cursor;
import com.cmbchina.domain.monitor.model.MonitorTrace.Detail;
import com.cmbchina.domain.monitor.model.MonitorTrace.Event;
import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.cmbchina.domain.monitor.model.MonitorTrace.Page;
import com.cmbchina.domain.monitor.model.MonitorTrace.Payload;
import com.cmbchina.domain.monitor.model.MonitorTrace.PayloadQuery;
import com.cmbchina.domain.monitor.model.MonitorTrace.Query;
import com.cmbchina.domain.monitor.support.MonitorTraceSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** 提供按批次分页的请求检索与完整阶段明细。 */
@Service
public class MonitorTraceService implements MonitorTraceApplicationService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS").withResolverStyle(ResolverStyle.STRICT);
    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;
    private static final int FINISH_DAYS = 2;
    private static final int TERM_LIMIT = 256;
    private static final String RULE_LINK = "RULE_EXECUTION_LINKED";

    @Autowired(required = false)
    private MonitorTraceSupport support;

    /** 检索批次并为当前页批量补齐专家和接口名称。 */
    @Override
    public Page query(Query query) {
        int pageSize = validate(query);
        if (support == null) {
            return new Page(Collections.emptyList(), null);
        }
        try {
            resolveNames(query);
            List<Event> starts = support.findStarts(query);
            if (starts.isEmpty()) {
                return new Page(Collections.emptyList(), null);
            }
            boolean hasNext = starts.size() > pageSize;
            List<Event> page = starts.subList(0, Math.min(pageSize, starts.size()));
            Set<String> ids = page.stream().map(Event::getBatchId).collect(Collectors.toSet());
            List<Event> events = support.findEvents(ids, page.get(page.size() - 1).getOccurredAt(), query.getEventsUntil());
            Map<String, List<Event>> byBatch = events.stream().collect(Collectors.groupingBy(Event::getBatchId));
            Map<String, NamedId> experts = experts(page);
            Map<String, NamedId> interfaces = interfaces(events);
            List<Batch> result = page.stream()
                    .map(start -> summarize(start, byBatch.getOrDefault(start.getBatchId(), Collections.emptyList()), experts, interfaces, query))
                    .collect(Collectors.toList());
            Cursor cursor = hasNext ? cursor(page.get(page.size() - 1)) : null;
            return new Page(result, cursor);
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    /** 查询列表选中批次，包含跨日的 HTTP 终态。 */
    @Override
    public Detail detail(Cursor locator) {
        String batchId = term(locator.getBatchId());
        LocalDateTime start = parse(locator.getStartedAt());
        if (batchId == null) {
            throw invalid("批次 ID 必填");
        }
        if (support == null) {
            return new Detail(null, Collections.emptyList());
        }
        try {
            List<Event> events = support.findEvents(Collections.singleton(batchId), TIME.format(start), TIME.format(start.plusDays(FINISH_DAYS)));
            Event entry = events.stream().filter(event -> isHttpPhase(event, "START") && start.equals(parse(event.getOccurredAt()))).findFirst()
                    .orElse(null);
            if (entry == null) {
                return new Detail(null, Collections.emptyList());
            }
            Map<String, NamedId> experts = experts(Collections.singletonList(entry));
            return new Detail(summarize(entry, events, experts, interfaces(events), null), events);
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    /** 按批次日期精确定位同一节点的请求和响应正文。 */
    @Override
    public List<Payload> payloads(PayloadQuery query) {
        String batchDate = term(query.getBatchDate());
        String batchId = term(query.getBatchId());
        String nodeKind = term(query.getNodeKind());
        String attemptId = term(query.getAttemptId());
        if (batchDate == null || batchId == null || attemptId == null || !("HTTP".equals(nodeKind) || "UPSTREAM".equals(nodeKind))) {
            throw invalid("批次日期、批次 ID、节点类型和尝试 ID 必填");
        }
        validateBatchDate(batchDate);
        if ("HTTP".equals(nodeKind) && !batchId.equals(attemptId)) {
            throw invalid("HTTP 的尝试 ID 必须等于批次 ID");
        }
        if (support == null) {
            return Collections.emptyList();
        }
        query.setBatchDate(batchDate);
        query.setBatchId(batchId);
        query.setNodeKind(nodeKind);
        query.setAttemptId(attemptId);
        try {
            return support.findPayloads(query);
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    private void validateBatchDate(String date) {
        try {
            LocalDate.parse(date, DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT));
        } catch (DateTimeParseException error) {
            throw invalid("批次日期格式为 yyyy-MM-dd");
        }
    }

    private int validate(Query query) {
        LocalDateTime start = parse(query.getStartTime());
        LocalDateTime end = parse(query.getEndTime());
        int limit = query.getPageSize() == null ? DEFAULT_SIZE : query.getPageSize();
        if (!start.isBefore(end)) {
            throw invalid("开始时间必须早于结束时间");
        }
        if (limit < 1 || limit > MAX_SIZE) {
            throw invalid("每页应为 1 至 100 条");
        }
        validateCursor(query.getCursor(), start, end);
        query.setPageSize(limit + 1);
        query.setEventsUntil(TIME.format(end.plusDays(FINISH_DAYS)));
        query.setTraceId(term(query.getTraceId()));
        query.setBatchId(term(query.getBatchId()));
        query.setRuleId(term(query.getRuleId()));
        query.setErrorCode(term(query.getErrorCode()));
        query.setErrorMessage(term(query.getErrorMessage()));
        query.setExpert(term(query.getExpert()));
        query.setInterfaceText(term(query.getInterfaceText()));
        return limit;
    }

    private void validateCursor(Cursor cursor, LocalDateTime start, LocalDateTime end) {
        if (cursor != null) {
            LocalDateTime instant = parse(cursor.getStartedAt());
            if (term(cursor.getBatchId()) == null || instant.isBefore(start) || !instant.isBefore(end)) {
                throw invalid("分页游标不在查询范围内");
            }
        }
    }

    private void resolveNames(Query query) {
        if (query.getExpert() != null) {
            query.setExpertIds(withExactId(query.getExpert(), support.findExpertIds(query.getExpert())));
        }
        if (query.getInterfaceText() != null) {
            query.setInterfaceIds(withExactId(query.getInterfaceText(), support.findInterfaceIds(query.getInterfaceText())));
        }
    }

    private List<String> withExactId(String term, List<String> names) {
        Set<String> ids = new LinkedHashSet<>(names);
        ids.add(term);
        return new ArrayList<>(ids);
    }

    private Map<String, NamedId> experts(List<Event> starts) {
        Set<String> ids = starts.stream().map(Event::getAgentId).filter(this::hasValue).collect(Collectors.toSet());
        return support.findExperts(ids);
    }

    private Map<String, NamedId> interfaces(List<Event> events) {
        Set<String> ids = events.stream().map(Event::getInterfaceId).filter(this::hasValue).collect(Collectors.toSet());
        return support.findInterfaces(ids);
    }

    private Batch summarize(Event start, List<Event> events, Map<String, NamedId> experts, Map<String, NamedId> interfaces, Query query) {
        Event finish = events.stream().filter(event -> isHttpPhase(event, "FINISH")).reduce((first, second) -> second).orElse(null);
        if (!hasValue(start.getTraceId())) {
            events.stream().map(Event::getTraceId).filter(this::hasValue).findFirst().ifPresent(start::setTraceId);
        }
        Event match = findMatch(events, query);
        Set<String> interfaceIds = new LinkedHashSet<>();
        if (match != null && hasValue(match.getInterfaceId())) {
            interfaceIds.add(match.getInterfaceId());
        }
        events.stream().map(Event::getInterfaceId).filter(this::hasValue).forEach(interfaceIds::add);
        List<NamedId> names = interfaceIds.stream().map(id -> interfaces.getOrDefault(id, new NamedId(id, id))).collect(Collectors.toList());
        NamedId expert = hasValue(start.getAgentId())
                ? experts.getOrDefault(start.getAgentId(), new NamedId(start.getAgentId(), start.getAgentId()))
                : null;
        String error = match == null ? firstError(events) : match.getErrorMessage();
        return new Batch(start, finish, expert, names, match == null ? null : match.getEventId(), error);
    }

    private Event findMatch(List<Event> events, Query query) {
        if (query == null
                || query.getRuleId() == null && query.getInterfaceIds() == null && query.getErrorCode() == null && query.getErrorMessage() == null) {
            return null;
        }
        List<Event> links = events.stream().filter(event -> RULE_LINK.equals(event.getKind()))
                .filter(event -> query.getRuleId() == null || query.getRuleId().equals(event.getRuleId()))
                .filter(event -> matchesInterface(event, query)).collect(Collectors.toList());
        boolean preferExecution = query.getInterfaceIds() != null && query.getRuleId() == null;
        return events.stream().filter(event -> matchesError(event, query)).filter(event -> matchesPath(event, links, query))
                .min(Comparator.comparing(event -> !preferExecution || !"EXECUTION".equals(event.getKind()))).orElse(null);
    }

    private boolean matchesPath(Event event, List<Event> links, Query query) {
        if (event.getQueryIndex() != null) {
            return (query.getRuleId() == null || query.getRuleId().equals(event.getRuleId())) && (query.getInterfaceIds() == null
                    || links.stream().anyMatch(link -> Objects.equals(link.getQueryIndex(), event.getQueryIndex())));
        }
        if (!matchesInterface(event, query)) {
            return false;
        }
        return query.getRuleId() == null
                || event.getExecutionId() != null && links.stream().anyMatch(link -> event.getExecutionId().equals(link.getExecutionId()));
    }

    private boolean matchesInterface(Event event, Query query) {
        return query.getInterfaceIds() == null || query.getInterfaceIds().contains(event.getInterfaceId());
    }

    private boolean matchesError(Event event, Query query) {
        return (query.getErrorCode() == null || query.getErrorCode().equals(event.getErrorCode()))
                && (query.getErrorMessage() == null || event.getErrorMessage() != null
                        && event.getErrorMessage().toLowerCase(Locale.ROOT).contains(query.getErrorMessage().toLowerCase(Locale.ROOT)));
    }

    private String firstError(List<Event> events) {
        return events.stream().map(Event::getErrorMessage).filter(this::hasValue).findFirst().orElse(null);
    }

    private boolean isHttpPhase(Event event, String phase) {
        return "HTTP".equals(event.getKind()) && phase.equals(event.getPhase());
    }

    private Cursor cursor(Event start) {
        Cursor cursor = new Cursor();
        cursor.setBatchId(start.getBatchId());
        cursor.setStartedAt(start.getOccurredAt());
        return cursor;
    }

    private String term(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > TERM_LIMIT) {
            throw invalid("查询条件不能超过 256 字符");
        }
        return trimmed;
    }

    private boolean hasValue(String value) {
        return value != null && !value.isEmpty();
    }

    private LocalDateTime parse(String timestamp) {
        if (timestamp == null) {
            throw invalid("时间必填");
        }
        try {
            return LocalDateTime.parse(timestamp, TIME);
        } catch (DateTimeParseException error) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "时间格式应为 yyyy-MM-dd HH:mm:ss.SSS", error);
        }
    }

    private BusinessException invalid(String message) {
        return new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), message, null);
    }
}
