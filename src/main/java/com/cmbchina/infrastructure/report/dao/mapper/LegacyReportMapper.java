package com.cmbchina.infrastructure.report.dao.mapper;
import com.cmbchina.infrastructure.report.dao.po.ReportOrganizationPo;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
/** 当前报表筛选选项查询。 */
@Mapper
public interface LegacyReportMapper {
    List<ReportOrganizationPo> filterOrganizations();

    List<String> filterLevels();

    List<com.cmbchina.infrastructure.report.dao.po.ReportPlanSkillPo> filterPlanSkills(@Param("bbkId") String bbkId, @Param("orgId") String orgId);
}
