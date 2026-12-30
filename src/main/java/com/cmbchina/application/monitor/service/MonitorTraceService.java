package com.cmbchina.application.monitor.service;

import com.cmbchina.application.monitor.api.MonitorTraceApplicationService;
import com.cmbchina.domain.monitor.model.ExpertDirectory;
import com.cmbchina.domain.monitor.model.MonitorTrace.Batch;
import com.cmbchina.domain.monitor.model.MonitorTrace.BatchCall;
import com.cmbchina.domain.monitor.model.MonitorTrace.ChainSummary;
import com.cmbchina.domain.monitor.model.MonitorTrace.Cursor;
import com.cmbchina.domain.monitor.model.MonitorTrace.Detail;
import com.cmbchina.domain.monitor.model.MonitorTrace.Event;
import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.cmbchina.domain.monitor.model.MonitorTrace.Page;
import com.cmbchina.domain.monitor.model.MonitorTrace.Payload;
import com.cmbchina.domain.monitor.model.MonitorTrace.PayloadQuery;
import com.cmbchina.domain.monitor.model.MonitorTrace.Query;
import com.cmbchina.domain.monitor.model.MonitorTrace.SuggestionQuery;
import com.cmbchina.domain.monitor.model.MonitorTrace.TimeRange;
import com.cmbchina.domain.monitor.model.MonitorTrace.TimelineWindow;
import com.cmbchina.domain.monitor.support.ExpertDirectorySupport;
import com.cmbchina.domain.monitor.support.MonitorTraceSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.cmbchina.infrastructure.common.util.BbkUtil;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** 提供按批次分页的请求检索与完整阶段明细。 */
@Service
public class MonitorTraceService implements MonitorTraceApplicationService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS").withResolverStyle(ResolverStyle.STRICT);
    private static final int DEFAULT_SIZE = 10;
    private static final int MAX_SIZE = 100;
    private static final int EXTERNAL_LOOKBACK_DAYS = 2;
    private static final int TERM_LIMIT = 256;
    private static final int MILLIS_SCALE = 3;
    private static final int MAX_BRANCHES = 45;
    private static final Set<String> PAYLOAD_KINDS = ImmutableSet.of("HTTP", "DOWNSTREAM", "UPSTREAM", "WORKFLOW", "SERVICE");
    private static final Set<String> CACHE_STATUSES = ImmutableSet.of("ALL_HIT", "PARTIAL_HIT", "ALL_MISS", "READ_ERROR", "NOT_QUERIED");
    private static final Set<String> STATUSES = ImmutableSet.of("SUCCESS", "PARTIAL_FAILURE", "FAILURE", "CANCELLED", "PENDING");
    private static final Set<String> CHAIN_TYPES = ImmutableSet.of("LIST", "PLAN", "MIXED", "UNKNOWN");
    private static final Comparator<Event> HTTP_EVENT_ORDER = Comparator.comparing(Event::getOccurredAt)
            .thenComparing(Event::getEntrypoint, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Event::getAgentId, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Event::getEventId);

    @Autowired(required = false)
    private MonitorTraceSupport support;
    @Autowired
    private ExpertDirectorySupport expertDirectory;

    @Value("${app.monitor.trace-finish-window-minutes}")
    private long finishWindowMinutes;

    /** 检索批次并为当前页批量补齐专家和接口名称。 */
    @Override
    public Page query(Query query) {
        resolveTime(query);
        validate(query);
        try {
            ExpertDirectory directory = expertDirectory.load();
            if (support == null) {
                return new Page(Collections.emptyList(), 0, 1);
            }
            resolveNames(query);
            long total = support.countStarts(query);
            if (total == 0) {
                return new Page(Collections.emptyList(), 0, 1);
            }
            int size = query.getPageSize();
            int pageNumber = Math.toIntExact(Math.min(query.getPageNumber(), (total - 1) / size + 1));
            query.setOffset((pageNumber - 1L) * size);
            List<Event> page = support.findStarts(query);
            if (page.isEmpty()) {
                return new Page(Collections.emptyList(), total, pageNumber);
            }
            Set<String> expertIds = page.stream().map(Event::getAttributedAgentId).filter(this::hasValue).collect(Collectors.toSet());
            Map<String, NamedId> experts = directory.find(expertIds);
            if (query.isChainMode()) {
                return new Page(chainPage(page, query, experts), total, pageNumber);
            }
            Set<String> ids = page.stream().map(Event::getBatchId).collect(Collectors.toSet());
            List<Event> events = support.findEvents(ids, page.get(page.size() - 1).getOccurredAt(), query.getEventsUntil(), false, null);
            Map<String, List<Event>> byBatch = events.stream().collect(Collectors.groupingBy(Event::getBatchId));
            Map<String, NamedId> interfaces = interfaces(events);
            List<Batch> result = page.stream().map(start -> summarize(start, byBatch.getOrDefault(start.getBatchId(), Collections.emptyList()),
                    start.getAttributedAgentId(), experts, interfaces, query)).collect(Collectors.toList());
            result.forEach(batch -> decorate(batch.getStart()));
            return new Page(withTimeRanges(result), total, pageNumber);
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    private List<Batch> chainPage(List<Event> page, Query query, Map<String, NamedId> experts) {
        List<TimelineWindow> windows = page.stream().map(this::timelineWindow).collect(Collectors.toList());
        Map<List<String>, ChainSummary> summaries = support.findChainSummaries(windows, query).stream()
                .collect(Collectors.toMap(row -> ImmutableList.of(row.getBatchId(), row.getTraceId()), row -> row));
        return page.stream().map(start -> {
            String branch = start.getBbkId();
            start.setBbkName(BbkUtil.getBbkId(branch).isEmpty() ? branch : BbkUtil.getBbkName(branch));
            ChainSummary row = summaries.get(ImmutableList.of(start.getBatchId(), start.getTraceId()));
            String id = start.getAttributedAgentId();
            Batch.BatchBuilder builder = Batch.builder().start(start).expert(hasValue(id) ? traceName(id, experts.get(id)) : null)
                    .interfaces(Collections.emptyList()).finish(rootFinish(start)).timeRange(rootTimeRange(start))
                    .errorMessage(start.getRootErrorMessage());
            if (row == null) {
                return builder.batchCallCount(0L).interfaceCount(0L).cacheStatuses(Collections.emptyList()).build();
            }
            return builder.batchCallCount(row.getBatchCallCount()).batchElapsedMillis(row.getBatchElapsedMillis())
                    .interfaceCount(row.getInterfaceCount()).cacheStatuses(cacheStatuses(row.isHit(), row.isMiss(), row.isReadError()))
                    .matchedEventId(row.getMatchedEventId())
                    .errorMessage(hasValue(start.getRootErrorMessage()) ? start.getRootErrorMessage() : row.getErrorMessage()).build();
        }).collect(Collectors.toList());
    }

    /** 查找请求链路筛选项。 */
    @Override
    public List<NamedId> suggestions(SuggestionQuery query) {
        String kind = query.getKind();
        if (!"expert".equals(kind) && !"interface".equals(kind)) {
            throw invalid("候选项类型无效");
        }
        String searchTerm = term(query.getTerm());
        try {
            if ("expert".equals(kind)) {
                return expertDirectory.load().suggestions(searchTerm, 20);
            }
            if (support == null) {
                return Collections.emptyList();
            }
            return support.findInterfaceSuggestions(searchTerm);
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
        String chainTraceId = validateRoot(locator);
        try {
            ExpertDirectory directory = expertDirectory.load();
            if (support == null) {
                return new Detail(null, Collections.emptyList());
            }
            List<Event> events = support.findEvents(Collections.singleton(batchId), TIME.format(start),
                    TIME.format(start.plusMinutes(finishWindowMinutes)), true, chainTraceId);
            events.forEach(this::decorate);
            Event entry = locator.isChainMode() ? findRoot(locator, start, batchId) : findEntry(events, start, term(locator.getAttemptId()));
            if (entry == null) {
                return new Detail(null, Collections.emptyList());
            }
            decorate(entry);
            if (locator.isChainMode()) {
                events = chainEvents(entry, events);
            }
            String expertId = detailExpert(entry, events);
            Map<String, NamedId> experts = !hasValue(expertId) ? Collections.emptyMap() : directory.find(Collections.singleton(expertId));
            List<Event> downstream = events.stream().filter(event -> isDownstream(event.getKind()) && hasValue(event.getInterfaceId()))
                    .collect(Collectors.toList());
            Set<String> interfaceIds = downstream.stream().map(Event::getInterfaceId).collect(Collectors.toSet());
            Map<String, String> addresses = support.findPublishedAddresses(interfaceIds);
            downstream.forEach(event -> event.setInterfaceAddress(addresses.get(event.getInterfaceId())));
            List<Event> callEvents = events.stream().filter(event -> event.getQueryIndex() == null).collect(Collectors.toList());
            Map<String, NamedId> interfaceNames = interfaces(events);
            events.stream().filter(event -> event.getQueryIndex() != null).forEach(event -> {
                NamedId name = interfaceNames.getOrDefault(event.getInterfaceId(), new NamedId(event.getInterfaceId(), null));
                event.setRuleInterfaceName(name.getName());
            });
            Batch batch = summarize(entry, callEvents, expertId, experts, interfaceNames, null);
            TimelineWindow window = timelineWindow(entry);
            Batch withRange = locator.isChainMode()
                    ? batch
                    : batch.toBuilder().timeRange(support.findTimeRanges(Collections.singletonList(window)).stream().findFirst().orElse(null))
                            .build();
            List<Event> timeline = detailTimeline(window, events, locator.isChainMode());
            timeline.forEach(this::decorate);
            return new Detail(withRange, timeline);
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    private String detailExpert(Event entry, List<Event> events) {
        if (entry.getRootStatus() != null) {
            return entry.getAgentId();
        }
        return events.stream().filter(event -> belongsToHttpAttempt(entry, event) && hasValue(event.getAgentId()))
                .min(Comparator.comparing((Event event) -> !"FINISH".equals(event.getPhase())).thenComparing(HTTP_EVENT_ORDER)).map(Event::getAgentId)
                .orElse(null);
    }

    private String validateRoot(Cursor locator) {
        String traceId = locator.isChainMode() ? term(locator.getTraceId()) : null;
        if (locator.isChainMode() && traceId == null) {
            throw invalid("链路详情需要跟踪 ID");
        }
        return traceId;
    }

    private Event findRoot(Cursor locator, LocalDateTime start, String batchId) {
        String traceId = term(locator.getTraceId());
        String attemptId = term(locator.getAttemptId());
        Query query = new Query();
        query.setChainMode(true);
        query.setBatchId(batchId);
        query.setTraceId(traceId);
        query.setStartTime(TIME.format(start));
        query.setEndTime(TIME.format(start.plusNanos(1000000)));
        query.setEventsUntil(TIME.format(start.plusMinutes(finishWindowMinutes)));
        query.setPageSize(1);
        return support.findStarts(query).stream().filter(event -> attemptId == null || attemptId.equals(event.getAttemptId())).findFirst()
                .orElse(null);
    }

    private List<Event> chainEvents(Event entry, List<Event> events) {
        return events.stream().filter(event -> Objects.equals(entry.getTraceId(), event.getTraceId()))
                .filter(event -> event.getOccurredAt().compareTo(entry.getOccurredAt()) >= 0).collect(Collectors.toList());
    }

    private Event findEntry(List<Event> events, LocalDateTime start, String attemptId) {
        return events.stream().filter(event -> isHttpPhase(event, "START") && start.equals(parse(event.getOccurredAt())))
                .filter(event -> attemptId == null || attemptId.equals(event.getAttemptId())).min(HTTP_EVENT_ORDER).orElse(null);
    }

    private boolean belongsToHttpAttempt(Event start, Event event) {
        return "HTTP".equals(event.getKind()) && Objects.equals(start.getAttemptId(), event.getAttemptId());
    }

    /** 以同一批量入口为锚点，避免筛选区间截断链路时间。 */
    private TimelineWindow timelineWindow(Event entry) {
        LocalDateTime anchor = parse(entry.getOccurredAt());
        return TimelineWindow.builder().batchId(entry.getBatchId()).traceId(hasValue(entry.getTraceId()) ? entry.getTraceId() : null)
                .anchorDay(entry.getAnchorDay()).engineFrom(entry.getOccurredAt()).externalFrom(TIME.format(anchor.minusDays(EXTERNAL_LOOKBACK_DAYS)))
                .to(TIME.format(anchor.plusMinutes(finishWindowMinutes))).build();
    }

    /** 按当前页批量查询阶段的时间边界。 */
    private List<Batch> withTimeRanges(List<Batch> batches) {
        List<TimelineWindow> windows = batches.stream().map(batch -> timelineWindow(batch.getStart())).collect(Collectors.toList());
        Map<String, TimeRange> ranges = support.findTimeRanges(windows).stream().collect(Collectors.toMap(TimeRange::getBatchId, range -> range));
        return batches.stream().map(batch -> batch.toBuilder().timeRange(ranges.get(batch.getStart().getBatchId())).build())
                .collect(Collectors.toList());
    }

    private List<Event> detailTimeline(TimelineWindow window, List<Event> events, boolean chainMode) {
        if (window.getTraceId() == null) {
            return events;
        }
        List<Event> timeline = new ArrayList<>(events);
        timeline.addAll(support.findExternalEvents(window.getBatchId(), window.getTraceId(), window.getExternalFrom(), window.getTo(), chainMode));
        timeline.sort(Comparator.comparing(Event::getOccurredAt).thenComparing(Event::getEventId));
        return timeline;
    }

    /** 按批次日期精确定位同一节点的请求和响应正文。 */
    @Override
    public List<Payload> payloads(PayloadQuery query) {
        String batchDate = term(query.getBatchDate());
        String batchId = term(query.getBatchId());
        String nodeKind = term(query.getNodeKind());
        String attemptId = term(query.getAttemptId());
        if (batchDate == null || batchId == null || attemptId == null || !PAYLOAD_KINDS.contains(nodeKind)) {
            throw invalid("批次日期、批次 ID、节点类型和尝试 ID 必填");
        }
        validateBatchDate(batchDate);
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

    private void resolveTime(Query query) {
        String mode = query.getTimeMode();
        if (mode == null || "CUSTOM".equals(mode)) {
            return;
        }
        LocalDateTime end = LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
        LocalDateTime start;
        if ("MINUTES".equals(mode) || "HOURS".equals(mode)) {
            int amount = parseDuration(query.getDuration());
            start = "MINUTES".equals(mode) ? end.minusMinutes(amount) : end.minusHours(amount);
        } else if ("TODAY".equals(mode)) {
            start = end.toLocalDate().atStartOfDay();
        } else if ("DAY_BEFORE_YESTERDAY".equals(mode)) {
            end = end.toLocalDate().minusDays(1).atStartOfDay();
            start = end.minusDays(1);
        } else if ("YESTERDAY".equals(mode)) {
            end = end.toLocalDate().atStartOfDay();
            start = end.minusDays(1);
        } else if ("DAY".equals(mode)) {
            start = end.minusDays(1);
        } else {
            throw invalid("时间范围类型无效");
        }
        query.setStartTime(TIME.format(start));
        query.setEndTime(TIME.format(end));
    }

    private int parseDuration(String duration) {
        if (duration == null || !duration.matches("[1-9][0-9]{0,3}")) {
            throw invalid("时间长度必须为正整数且不超过 24 小时");
        }
        return Integer.parseInt(duration);
    }

    private void validateTimeRange(Query query, LocalDateTime start, LocalDateTime end) {
        if (!start.isBefore(end)) {
            throw invalid("开始时间必须早于结束时间");
        }
        if (query.isChainMode() && !ChainStatisticsService.withinMonitorDates(start, end)) {
            throw invalid("请选择最近六个月内的有效日期范围");
        }
        if (!query.isChainMode() && end.isAfter(start.plusDays(1))) {
            throw invalid("时间范围不能超过 24 小时");
        }
    }

    private void validateChainTypes(Query query) {
        String type = query.getDataType();
        if (type != null && (!query.isChainMode() || (!"PROD".equals(type) && !"DEBUG".equals(type)))) {
            throw invalid("链路数据类型仅支持 PROD 或 DEBUG");
        }
        if (query.getChainType() == null) {
            return;
        }
        List<String> types = query.getChainType().stream().map(this::term).filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (!types.isEmpty() && !query.isChainMode()) {
            throw invalid("链路类型仅限链路模式");
        }
        validateSelections(types, CHAIN_TYPES, "链路类型支持 LIST、PLAN、MIXED 或 UNKNOWN");
        query.setChainType(types);
    }

    private Long minElapsedMillis(boolean chainMode, BigDecimal seconds, String label) {
        if (seconds == null) {
            return null;
        }
        if (!chainMode) {
            throw invalid(label + "仅支持链路模式");
        }
        if (seconds.signum() < 0 || seconds.scale() > 0) {
            throw invalid(label + "必须为非负整数秒");
        }
        try {
            return seconds.scaleByPowerOfTen(MILLIS_SCALE).longValueExact();
        } catch (ArithmeticException error) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), label + "超出范围", error);
        }
    }

    private void validate(Query query) {
        LocalDateTime start = parse(query.getStartTime());
        LocalDateTime end = parse(query.getEndTime());
        int limit = query.getPageSize() == null ? DEFAULT_SIZE : query.getPageSize();
        validateTimeRange(query, start, end);
        if (limit < 1 || limit > MAX_SIZE) {
            throw invalid("每页应为 1 至 100 条");
        }
        int pageNumber = query.getPageNumber() == null ? 1 : query.getPageNumber();
        if (pageNumber < 1) {
            throw invalid("页码必须大于等于 1");
        }
        validateSelections(query.getStatuses(), STATUSES, "请求状态无效");
        validateChainTypes(query);
        query.setMinElapsedMillis(minElapsedMillis(query.isChainMode(), query.getMinElapsedSeconds(), "总耗时下限"));
        query.setMinBatchElapsedMillis(minElapsedMillis(query.isChainMode(), query.getMinBatchElapsedSeconds(), "批量耗时下限"));
        validateSelections(query.getCacheStatuses(), CACHE_STATUSES, "缓存结果无效");
        query.setPageNumber(pageNumber);
        query.setPageSize(limit);
        query.setFinishWindowMinutes(finishWindowMinutes);
        query.setEventsUntil(TIME.format(end.plusMinutes(finishWindowMinutes)));
        query.setTraceId(term(query.getTraceId()));
        query.setBatchId(term(query.getBatchId()));
        query.setErrorMessage(term(query.getErrorMessage()));
        query.setKeyword(term(query.getKeyword()));
        query.setExpert(term(query.getExpert()));
        query.setExpertId(term(query.getExpertId()));
        if (query.isUnattributedOnly() && (query.getExpert() != null || query.getExpertId() != null)) {
            throw invalid("未归属筛选不能同时选择领域专家");
        }
        query.setInterfaceText(term(query.getInterfaceText()));
        query.setInterfaceId(term(query.getInterfaceId()));
        query.setWorkflowId(term(query.getWorkflowId()));
        query.setBbkIds(resolveBbkIds(query.getBbkIds()));
        query.setSapId(term(query.getSapId()));
    }

    private void validateSelections(List<String> selections, Set<String> allowed, String message) {
        if (selections != null && (selections.size() > allowed.size() || !selections.stream().allMatch(allowed::contains))) {
            throw invalid(message);
        }
    }

    private void resolveNames(Query query) {
        if (!query.isUnattributedOnly() && query.getExpertId() != null) {
            query.setExpertIds(Collections.singletonList(query.getExpertId()));
        } else if (!query.isUnattributedOnly() && query.getExpert() != null) {
            query.setExpertIds(Collections.singletonList(query.getExpert()));
        }
        if (query.getInterfaceId() != null) {
            query.setInterfaceIds(Collections.singletonList(query.getInterfaceId()));
        } else if (query.getInterfaceText() != null) {
            query.setInterfaceIds(withExactId(query.getInterfaceText(), support.findInterfaceIds(query.getInterfaceText())));
        }
    }

    private List<String> resolveBbkIds(List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        if (values.size() > MAX_BRANCHES) {
            throw invalid("分行最多选择 45 项");
        }
        Set<String> ids = new LinkedHashSet<>();
        for (String value : values) {
            String normalized = term(value);
            if (normalized != null) {
                String id = BbkUtil.getBbkId(normalized);
                ids.addAll(BbkUtil.branchIds(id.isEmpty() ? normalized : id));
            }
        }
        return ids.isEmpty() ? null : new ArrayList<>(ids);
    }

    private void decorate(Event event) {
        event.setBbkName(BbkUtil.getBbkName(event.getBbkId()));
    }

    private List<String> withExactId(String term, List<String> names) {
        Set<String> ids = new LinkedHashSet<>(names);
        ids.add(term);
        return new ArrayList<>(ids);
    }

    private Map<String, NamedId> interfaces(List<Event> events) {
        Set<String> ids = events.stream().map(Event::getInterfaceId).filter(this::hasValue).collect(Collectors.toSet());
        return support.findInterfaces(ids);
    }

    private NamedId traceName(String id, NamedId identity) {
        if (identity == null) {
            return new NamedId(id, id);
        }
        return identity.getName() == null ? new NamedId(id, id, identity.getOwnerId(), identity.getOwnerName()) : identity;
    }

    private Batch summarize(Event start, List<Event> source, String expertId, Map<String, NamedId> experts, Map<String, NamedId> interfaces,
            Query query) {
        List<Event> events = start.getRootStatus() == null ? source : chainEvents(start, source);
        if (!hasValue(start.getTraceId())) {
            events.stream().map(Event::getTraceId).filter(this::hasValue).findFirst().ifPresent(start::setTraceId);
        }
        Event match = findMatch(events, query);
        List<NamedId> names = summaryInterfaces(start, events, match, interfaces);
        NamedId expert = hasValue(expertId) ? traceName(expertId, experts.get(expertId)) : null;
        String error = match == null ? firstError(events) : match.getErrorMessage();
        Batch.BatchBuilder builder = Batch.builder().start(start).expert(expert).interfaces(names).cacheStatuses(cacheStatuses(events))
                .matchedEventId(match == null ? null : match.getEventId()).errorMessage(error);
        return finishSummary(start, events, builder);
    }

    private List<NamedId> summaryInterfaces(Event start, List<Event> events, Event match, Map<String, NamedId> interfaces) {
        if (start.getRootStatus() != null) {
            return events.stream().filter(event -> "EXECUTION".equals(event.getKind()) && "START".equals(event.getPhase())).map(Event::getInterfaceId)
                    .filter(this::hasValue).distinct().map(id -> traceName(id, interfaces.get(id))).collect(Collectors.toList());
        }
        Set<String> interfaceIds = new LinkedHashSet<>();
        if (match != null && hasValue(match.getInterfaceId())) {
            interfaceIds.add(match.getInterfaceId());
        }
        events.stream().map(Event::getInterfaceId).filter(this::hasValue).forEach(interfaceIds::add);
        return interfaceIds.stream().map(id -> traceName(id, interfaces.get(id))).collect(Collectors.toList());
    }

    private Batch finishSummary(Event start, List<Event> events, Batch.BatchBuilder builder) {
        if (start.getRootStatus() == null) {
            Event finish = events.stream().filter(event -> isHttpPhase(event, "FINISH") && belongsToHttpAttempt(start, event)).min(HTTP_EVENT_ORDER)
                    .orElse(null);
            return builder.finish(finish).build();
        }
        if (hasValue(start.getRootErrorMessage())) {
            builder.errorMessage(start.getRootErrorMessage());
        }
        return builder.finish(rootFinish(start)).timeRange(rootTimeRange(start)).build();
    }

    /** 弹框仅读取指定链路的批量及配置接口事件。 */
    @Override
    public List<BatchCall> batchCalls(Cursor locator) {
        String batchId = term(locator.getBatchId());
        String traceId = term(locator.getTraceId());
        LocalDateTime start = parse(locator.getStartedAt());
        if (batchId == null || traceId == null) {
            throw invalid("批次 ID 和跟踪 ID 必填");
        }
        if (support == null) {
            return Collections.emptyList();
        }
        TimelineWindow window = TimelineWindow.builder().batchId(batchId).traceId(traceId).engineFrom(TIME.format(start))
                .to(TIME.format(start.plusMinutes(finishWindowMinutes))).build();
        try {
            return groupBatchCalls(support.findBatchCallEvents(window));
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    private List<BatchCall> groupBatchCalls(List<Event> events) {
        List<Event> http = events.stream().filter(event -> "HTTP".equals(event.getKind())).collect(Collectors.toList());
        List<Event> legacy = http.stream().filter(event -> !hasValue(event.getAttemptId())).collect(Collectors.toList());
        boolean singlePair = legacy.size() == 2 && "START".equals(legacy.get(0).getPhase()) && "FINISH".equals(legacy.get(1).getPhase());
        boolean hasFinish = legacy.stream().anyMatch(event -> "FINISH".equals(event.getPhase()));
        // 无调用标识且不能唯一配对时，按终态逐条展示，避免起止事件重复计次。
        Map<String, List<Event>> attempts = http.stream()
                .filter(event -> hasValue(event.getAttemptId()) || singlePair || !hasFinish || "FINISH".equals(event.getPhase()))
                .collect(Collectors.groupingBy(event -> batchCallKey(event, singlePair), Maps::newLinkedHashMap, Collectors.toList()));
        List<BatchCall> calls = attempts.values().stream().map(this::batchCall).collect(Collectors.toList());
        if (calls.isEmpty()) {
            return calls;
        }
        return countInterfaces(calls, events);
    }

    private String batchCallKey(Event event, boolean singlePair) {
        if (hasValue(event.getAttemptId())) {
            return "attempt:" + event.getAttemptId();
        }
        return singlePair ? "legacy" : "event:" + event.getEventId();
    }

    private BatchCall batchCall(List<Event> group) {
        Event first = group.get(0);
        String id = first.getAttemptId();
        String startedAt = group.stream().filter(event -> "START".equals(event.getPhase())).map(Event::getOccurredAt).findFirst().orElse(null);
        Event finish = group.stream().filter(event -> "FINISH".equals(event.getPhase()))
                .min(Comparator.comparing(event -> event.getElapsedMillis() == null)).orElse(null);
        return BatchCall.builder().eventId(first.getEventId()).attemptId(id).startedAt(startedAt)
                .endedAt(finish == null ? null : finish.getOccurredAt()).status(finish == null ? "PENDING" : finish.getOutcome())
                .elapsedMillis(finish == null ? null : finish.getElapsedMillis()).build();
    }

    private List<BatchCall> countInterfaces(List<BatchCall> calls, List<Event> events) {
        Map<String, BatchCall> byId = calls.stream().filter(call -> hasValue(call.getAttemptId()))
                .collect(Collectors.toMap(BatchCall::getAttemptId, call -> call));
        Map<String, List<Event>> executions = events.stream().filter(event -> "EXECUTION".equals(event.getKind()))
                .collect(Collectors.groupingBy(event -> hasValue(event.getExecutionId()) ? event.getExecutionId() : event.getEventId()));
        Map<String, Set<String>> counts = Maps.newHashMap();
        Set<String> unknown = Sets.newHashSet();
        for (List<Event> execution : executions.values()) {
            String parent = execution.stream().map(Event::getParentAttemptId).filter(this::hasValue).findFirst().orElse(null);
            if (hasValue(parent) && !byId.containsKey(parent) && byId.size() == calls.size()) {
                continue;
            }
            List<BatchCall> owners = byId.containsKey(parent) ? Collections.singletonList(byId.get(parent)) : ownersByTime(calls, execution);
            if (owners.size() == 1) {
                counts.computeIfAbsent(owners.get(0).getEventId(), key -> Sets.newHashSet()).add(execution.get(0).getInterfaceId());
            } else {
                owners.forEach(call -> unknown.add(call.getEventId()));
            }
        }
        return calls.stream()
                .map(call -> call.toBuilder()
                        .interfaceCount(
                                unknown.contains(call.getEventId()) ? null : counts.getOrDefault(call.getEventId(), Collections.emptySet()).size())
                        .build())
                .collect(Collectors.toList());
    }

    /** 缺少关联标识时只接受唯一归属，重叠窗口不重复分摊。 */
    private List<BatchCall> ownersByTime(List<BatchCall> calls, List<Event> execution) {
        if (calls.size() == 1) {
            return calls;
        }
        Event first = execution.get(0);
        String from = hasValue(first.getStartedAt()) ? first.getStartedAt() : first.getOccurredAt();
        String to = execution.get(execution.size() - 1).getOccurredAt();
        return calls.stream().filter(call -> call.getStartedAt() == null || call.getStartedAt().compareTo(from) <= 0)
                .filter(call -> call.getEndedAt() == null || call.getEndedAt().compareTo(to) >= 0).collect(Collectors.toList());
    }

    private Event rootFinish(Event start) {
        if (start.getRootFinishId() == null) {
            return null;
        }
        Event finish = new Event();
        finish.setEventId(start.getRootFinishId());
        finish.setBatchId(start.getBatchId());
        finish.setTraceId(start.getTraceId());
        finish.setKind(start.getKind());
        finish.setAttemptId(start.getAttemptId());
        finish.setOccurredAt(start.getRootEndText());
        finish.setPhase("FINISH");
        finish.setOutcome(start.getRootStatus());
        finish.setErrorMessage(start.getRootErrorMessage());
        return finish;
    }

    private TimeRange rootTimeRange(Event start) {
        if (start.getRootEndText() == null || start.getRootElapsed() == null) {
            return null;
        }
        TimeRange range = new TimeRange();
        range.setBatchId(start.getBatchId());
        range.setStartedAt(start.getOccurredAt());
        range.setEndedAt(start.getRootEndText());
        range.setElapsedMillis(start.getRootElapsed());
        return range;
    }

    private List<String> cacheStatuses(List<Event> events) {
        Set<String> results = events.stream().filter(event -> "EXECUTION".equals(event.getKind()) && "FINISH".equals(event.getPhase()))
                .map(Event::getCacheResult).collect(Collectors.toSet());
        return cacheStatuses(results.contains("HIT"), results.contains("MISS"), results.contains("READ_ERROR"));
    }

    private List<String> cacheStatuses(boolean hit, boolean miss, boolean readError) {
        ImmutableList.Builder<String> statuses = ImmutableList.builder();
        if (hit) {
            statuses.add(miss ? "PARTIAL_HIT" : "ALL_HIT");
        } else if (miss) {
            statuses.add("ALL_MISS");
        }
        if (readError) {
            statuses.add("READ_ERROR");
        }
        return statuses.build();
    }

    private Event findMatch(List<Event> events, Query query) {
        if (query == null || query.getInterfaceIds() == null && query.getErrorMessage() == null) {
            return null;
        }
        boolean preferExecution = query.getInterfaceIds() != null;
        return events.stream().filter(event -> matchesError(event, query)).filter(event -> matchesInterface(event, query))
                .min(Comparator.comparing(event -> !preferExecution || !"EXECUTION".equals(event.getKind()))).orElse(null);
    }

    private boolean matchesInterface(Event event, Query query) {
        return query.getInterfaceIds() == null || query.getInterfaceIds().contains(event.getInterfaceId());
    }

    private boolean matchesError(Event event, Query query) {
        return query.getErrorMessage() == null || event.getErrorMessage() != null
                && event.getErrorMessage().toLowerCase(Locale.ROOT).contains(query.getErrorMessage().toLowerCase(Locale.ROOT));
    }

    private String firstError(List<Event> events) {
        return events.stream().map(Event::getErrorMessage).filter(this::hasValue).findFirst().orElse(null);
    }

    private boolean isHttpPhase(Event event, String phase) {
        return "HTTP".equals(event.getKind()) && phase.equals(event.getPhase());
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

    private boolean isDownstream(String kind) {
        return "DOWNSTREAM".equals(kind) || "UPSTREAM".equals(kind);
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
