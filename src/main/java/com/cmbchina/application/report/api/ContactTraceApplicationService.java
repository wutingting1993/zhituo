package com.cmbchina.application.report.api;

import com.cmbchina.application.report.api.dto.ContactTraceRequest;
import com.cmbchina.application.report.api.dto.ContactTraceResponse;

/** 真实接触链路用例。 */
public interface ContactTraceApplicationService {
    /** 应用四项筛选，独立统计真实接触。 */
    ContactTraceResponse trace(ContactTraceRequest request);
}
