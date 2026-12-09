package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.domain.monitor.model.MonitorTrace.Event;
import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.cmbchina.domain.monitor.model.MonitorTrace.Payload;
import com.cmbchina.domain.monitor.model.MonitorTrace.PayloadQuery;
import com.cmbchina.domain.monitor.model.MonitorTrace.Query;
import com.cmbchina.domain.monitor.support.MonitorTraceSupport;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorNameMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorNameRecord;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorTraceMapper;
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
    public List<Event> findEvents(Set<String> ids, String from, String to) {
        return traceMapper.findEvents(ids, from, to);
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
    public Map<String, NamedId> findExperts(Set<String> ids) {
        return ids.isEmpty() ? Collections.emptyMap() : names(nameMapper.findExperts(ids));
    }

    @Override
    public Map<String, NamedId> findInterfaces(Set<String> ids) {
        return ids.isEmpty() ? Collections.emptyMap() : names(nameMapper.findInterfaces(ids));
    }

    private Map<String, NamedId> names(List<MonitorNameRecord> records) {
        return records.stream().filter(record -> record.getName() != null && !record.getName().isEmpty())
                .collect(Collectors.toMap(MonitorNameRecord::getId, record -> new NamedId(record.getId(), record.getName()),
                        (first, second) -> first.getName().compareTo(second.getName()) <= 0 ? first : second));
    }
}
