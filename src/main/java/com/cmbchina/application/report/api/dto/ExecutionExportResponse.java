package com.cmbchina.application.report.api.dto;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

/** 执行视角 Excel 导出所需的完整聚合数据。 */
@Getter
@Builder
public class ExecutionExportResponse {
    private List<ExecutionBranchRow> branches;
    private List<ExecutionSkillRow> skills;
    private List<ExecutionManagerRow> managers;
    private List<ExecutionManagerSkillRow> managerSkills;
}
