package com.cmbchina.application.monitor.api;

import com.cmbchina.domain.monitor.model.MonitorTrace.Cursor;
import com.cmbchina.domain.monitor.model.MonitorTrace.Detail;
import com.cmbchina.domain.monitor.model.MonitorTrace.Page;
import com.cmbchina.domain.monitor.model.MonitorTrace.Payload;
import com.cmbchina.domain.monitor.model.MonitorTrace.PayloadQuery;
import com.cmbchina.domain.monitor.model.MonitorTrace.Query;
import java.util.List;

/** 请求链路查询入口。 */
public interface MonitorTraceApplicationService {
    Page query(Query query);

    Detail detail(Cursor locator);

    List<Payload> payloads(PayloadQuery query);
}
