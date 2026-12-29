package com.cmbchina.application.monitor.api;

import com.cmbchina.application.monitor.api.dto.ErrorRuleCheck;
import com.cmbchina.application.monitor.api.dto.ErrorTypeRequest;
import com.cmbchina.application.monitor.api.dto.ErrorTypeRow;
import java.util.List;

/** 管理任务监控的失败分类。 */
public interface ErrorTypeApplicationService {
    List<ErrorTypeRow> list();

    String save(ErrorTypeRequest request);

    void delete(String id);

    boolean check(ErrorRuleCheck request);
}
