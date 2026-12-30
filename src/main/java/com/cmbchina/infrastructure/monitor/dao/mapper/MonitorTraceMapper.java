package com.cmbchina.infrastructure.monitor.dao.mapper;

import com.cmbchina.domain.monitor.model.MonitorTrace.ChainSummary;
import com.cmbchina.domain.monitor.model.MonitorTrace.Event;
import com.cmbchina.domain.monitor.model.MonitorTrace.Payload;
import com.cmbchina.domain.monitor.model.MonitorTrace.PayloadQuery;
import com.cmbchina.domain.monitor.model.MonitorTrace.Query;
import com.cmbchina.domain.monitor.model.MonitorTrace.TimeRange;
import com.cmbchina.domain.monitor.model.MonitorTrace.TimelineWindow;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Param;

/** 查询 ClickHouse 批次入口与阶段明细。 */
public interface MonitorTraceMapper {
    long countStarts(Query query);

    List<Event> findStarts(Query query);

    List<ChainSummary> findChainSummaries(@Param("windows") List<TimelineWindow> windows, @Param("query") Query query);

    List<Event> findBatchCallEvents(TimelineWindow window);

    List<Event> findEvents(@Param("ids") Set<String> batchIds, @Param("from") String from, @Param("to") String to,
            @Param("includeRuleFailures") boolean includeRuleFailures, @Param("chainTraceId") String chainTraceId);

    List<Event> findExternalEvents(@Param("batchId") String batchId, @Param("traceId") String traceId, @Param("from") String from,
            @Param("to") String to, @Param("chainMode") boolean chainMode);

    List<TimeRange> findTimeRanges(@Param("windows") List<TimelineWindow> windows);

    List<Payload> findPayloads(PayloadQuery query);
}
