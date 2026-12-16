package com.cmbchina.infrastructure.monitor.supportimpl;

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
import com.google.common.collect.Maps;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 从明细表及配置库读取链路数据。 */
@Component
@ConditionalOnProperty(name = "app.monitor.mock-enabled", havingValue = "false", matchIfMissing = true)
public class MonitorTraceSupportImpl implements MonitorTraceSupport {
    @Autowired
    private MonitorTraceMapper traceMapper;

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
    public List<Event> findEvents(Set<String> ids, String from, String to, boolean includeRuleFailures) {
        return traceMapper.findEvents(ids, from, to, includeRuleFailures);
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
