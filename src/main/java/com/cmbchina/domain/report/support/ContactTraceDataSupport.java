package com.cmbchina.domain.report.support;

import com.cmbchina.domain.report.model.ContactTraceStatistics;
import com.cmbchina.domain.report.model.ReportQuery;
import java.util.Map;
import java.util.List;

/** 分批查询真实接触和技能证据的支持能力。 */
public interface ContactTraceDataSupport {
    /** 独立返回配置范围，不读取接触或技能明细。 */
    Map<String, List<String>> skillGroups();

    /** 返回完整统计；任何批次失败时整体失败。 */
    ContactTraceStatistics trace(ReportQuery query);
}
