package com.cmbchina.application.monitor.api;

import com.cmbchina.application.monitor.api.dto.SkillRuntimeRequest;
import com.cmbchina.application.monitor.api.dto.SkillRuntimeRow;
import java.util.List;

/** 提供专家链路统计。 */
public interface SkillRuntimeApplicationService {
    List<SkillRuntimeRow> statistics(SkillRuntimeRequest request);
}
