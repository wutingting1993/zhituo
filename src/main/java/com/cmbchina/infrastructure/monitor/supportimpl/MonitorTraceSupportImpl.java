package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.domain.monitor.model.MonitorTrace.ChainSummary;
import com.cmbchina.domain.monitor.model.MonitorTrace.Event;
import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.cmbchina.domain.monitor.model.MonitorTrace.Payload;
import com.cmbchina.domain.monitor.model.MonitorTrace.PayloadQuery;
import com.cmbchina.domain.monitor.model.MonitorTrace.Query;
import com.cmbchina.domain.monitor.model.MonitorTrace.TimeRange;
import com.cmbchina.domain.monitor.model.MonitorTrace.TimelineWindow;
import com.cmbchina.domain.monitor.support.MonitorTraceSupport;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorNameMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorNameRecord;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorTraceMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.stereotype.Component;

/** 从明细表及配置库读取链路数据。 */
@Component
@ConditionalOnProperty(name = "app.monitor.mock-enabled", havingValue = "false", matchIfMissing = true)
public class MonitorTraceSupportImpl implements MonitorTraceSupport {
    @Autowired
    private MonitorTraceMapper traceMapper;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private MonitorNameMapper nameMapper;

    @Override
    public long countStarts(Query query) {
        return traceMapper.countStarts(query);
    }

    @Override
    public List<Event> findStarts(Query query) {
        return traceMapper.findStarts(query);
    }

    @Override
    public List<ChainSummary> findChainSummaries(List<TimelineWindow> windows, Query query) {
        return traceMapper.findChainSummaries(windows, query);
    }

    @Override
    public List<Event> findBatchCallEvents(TimelineWindow window) {
        return traceMapper.findBatchCallEvents(window);
    }

    @Override
    public List<Event> findEvents(Set<String> ids, String from, String to, boolean includeRuleFailures) {
        List<Event> events = traceMapper.findEvents(ids, from, to, includeRuleFailures);
        if (!includeRuleFailures) {
            return events;
        }
        List<Event> details = Lists.newArrayList();
        for (Event event : events) {
            if ("RULE_FAILURE_ITEMS".equals(event.getErrorCode())
                    && ("RULE_LOOKUP".equals(event.getKind()) || "RULE_PARSE".equals(event.getKind()))) {
                expandRuleFailures(event, details);
            } else {
                details.add(event);
            }
        }
        details.sort(Comparator.comparing(Event::getOccurredAt).thenComparing(Event::getEventId));
        return details;
    }

    /** 还原每个失败项的时间和请求归属，保持历史链路详情的单项事件结构。 */
    private void expandRuleFailures(Event group, List<Event> details) {
        try {
            Event[] items = mapper.readValue(group.getErrorMessage(), Event[].class);
            for (int index = 0; index < items.length; index++) {
                Event item = items[index];
                item.setEventId(group.getEventId() + "-" + (index + 1));
                item.setBatchId(group.getBatchId());
                item.setTraceId(group.getTraceId());
                item.setEntrypoint(group.getEntrypoint());
                item.setAgentId(group.getAgentId());
                item.setAgentVersion(group.getAgentVersion());
                item.setBbkId(group.getBbkId());
                item.setSapId(group.getSapId());
                item.setAttemptId(group.getAttemptId());
                item.setParentAttemptId(group.getParentAttemptId());
                item.setKind(group.getKind());
                item.setPhase(group.getPhase());
                item.setOutcome(group.getOutcome());
                details.add(item);
            }
        } catch (JsonProcessingException error) {
            throw new DataRetrievalFailureException("规则失败明细解析失败", error);
        }
    }

    @Override
    public List<Event> findExternalEvents(String batchId, String traceId, String from, String to) {
        return traceMapper.findExternalEvents(batchId, traceId, from, to);
    }

    @Override
    public List<TimeRange> findTimeRanges(List<TimelineWindow> windows) {
        return traceMapper.findTimeRanges(windows);
    }

    @Override
    public List<Payload> findPayloads(PayloadQuery query) {
        return traceMapper.findPayloads(query);
    }

    @Override
    public List<String> findExpertIds(String term) {
        return nameMapper.findExpertIds(term);
    }

    @Override
    public List<String> findInterfaceIds(String term) {
        return nameMapper.findInterfaceIds(term);
    }

    @Override
    public List<NamedId> findSuggestions(String kind, String term) {
        return nameMapper.findSuggestions(kind, term).stream().map(record -> new NamedId(record.getId(), record.getName()))
                .collect(Collectors.toList());
    }

    @Override
    public Map<String, NamedId> findExperts(Set<String> ids) {
        return nameMapper.findNames(false, ids);
    }

    @Override
    public Map<String, NamedId> findInterfaces(Set<String> ids) {
        return nameMapper.findNames(true, ids);
    }

    @Override
    public Map<String, String> findPublishedAddresses(Set<String> ids) {
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> addresses = Maps.newHashMap();
        for (MonitorNameRecord record : nameMapper.findPublishedAddresses(ids)) {
            String address = displayAddress(record.getUrl());
            if (address != null) {
                addresses.put(record.getId(), address);
            }
        }
        return addresses;
    }

    /** 仅展示 HTTP 地址的主机、端口和路径。 */
    private String displayAddress(String value) {
        try {
            URL url = new URL(value);
            if (url.getHost().isEmpty() || !("https".equals(url.getProtocol()) || "http".equals(url.getProtocol()))) {
                return null;
            }
            String port = url.getPort() < 0 ? "" : ":" + url.getPort();
            return url.getProtocol() + "://" + url.getHost() + port + url.getPath();
        } catch (MalformedURLException invalidAddress) {
            return null;
        }
    }

}
