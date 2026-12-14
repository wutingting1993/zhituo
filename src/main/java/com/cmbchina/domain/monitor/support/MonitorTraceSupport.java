package com.cmbchina.domain.monitor.support;

import com.cmbchina.domain.monitor.model.MonitorTrace.Event;
import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.cmbchina.domain.monitor.model.MonitorTrace.Payload;
import com.cmbchina.domain.monitor.model.MonitorTrace.PayloadQuery;
import com.cmbchina.domain.monitor.model.MonitorTrace.Query;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 读取阶段事件，以及配置库中的专家和接口名称。 */
public interface MonitorTraceSupport {
    long countStarts(Query query);

    List<Event> findStarts(Query query);

    List<Event> findEvents(Set<String> batchIds, String from, String to, boolean includeRuleFailures);

    List<Payload> findPayloads(PayloadQuery query);

    List<String> findExpertIds(String term);

    List<String> findInterfaceIds(String term);

    List<NamedId> findSuggestions(String kind, String term);

    Map<String, NamedId> findExperts(Set<String> ids);

    Map<String, NamedId> findInterfaces(Set<String> ids);

    Map<String, String> findPublishedAddresses(Set<String> ids);
}
