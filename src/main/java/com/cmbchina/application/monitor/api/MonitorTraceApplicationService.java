package com.cmbchina.application.monitor.api;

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

/** 请求链路查询入口。 */
public interface MonitorTraceApplicationService {
    Page query(Query query);

    List<NamedId> suggestions(SuggestionQuery query);

    Detail detail(Cursor locator);

    List<BatchCall> batchCalls(Cursor locator);

    List<Payload> payloads(PayloadQuery query);
}
