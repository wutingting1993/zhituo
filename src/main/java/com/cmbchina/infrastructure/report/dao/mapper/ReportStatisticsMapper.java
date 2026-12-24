package com.cmbchina.infrastructure.report.dao.mapper;

import com.cmbchina.infrastructure.report.dao.po.ReportPlanSkillPo;
import com.cmbchina.infrastructure.report.dao.po.ReportSkillOptionPo;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 当前报表筛选选项查询。 */
@Mapper
public interface ReportStatisticsMapper {
    List<ReportSkillOptionPo> filterSkills();

    List<ReportSkillOptionPo> filterTaskSkills(@Param("rows") List<ReportPlanSkillPo> rows);
}
