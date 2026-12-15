package com.cmbchina.infrastructure.report.dao.mapper;

import com.cmbchina.domain.report.model.ReportDimension;
import com.cmbchina.domain.report.model.ReportQuery;
import com.cmbchina.infrastructure.report.dao.po.ReportStatisticsPo;
import com.cmbchina.infrastructure.report.dao.po.ReportPlanSkillPo;
import com.cmbchina.infrastructure.report.dao.po.ReportSkillOptionPo;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 当前报表页面的排程、推荐及行为统计查询。 */
@Mapper
public interface ReportStatisticsMapper {
    List<ReportStatisticsPo> scheduleStats(@Param("query") ReportQuery query,
            @Param("dimension") ReportDimension dimension);

    /** 一次查询规划、技能和覆盖支行，保留无分发目标的排程。 */
    List<ReportStatisticsPo> summaryScheduleStats(@Param("query") ReportQuery query);

    List<ReportStatisticsPo> coverageStats(@Param("query") ReportQuery query);

    List<ReportStatisticsPo> resultStats(@Param("query") ReportQuery query,
            @Param("dimension") ReportDimension dimension);

    List<ReportStatisticsPo> actionStats(@Param("query") ReportQuery query,
            @Param("dimension") ReportDimension dimension);

    List<ReportStatisticsPo> aggregateOptions(@Param("query") ReportQuery query,
            @Param("dimension") ReportDimension dimension);

    List<ReportSkillOptionPo> filterSkills();

    List<ReportSkillOptionPo> filterTaskSkills(@Param("rows") List<ReportPlanSkillPo> rows);

    List<ReportStatisticsPo> branchPage(@Param("query") ReportQuery query,
            @Param("dimension") ReportDimension dimension, @Param("sortKey") String sortKey,
            @Param("sortDir") String sortDir, @Param("offset") long offset, @Param("pageSize") int pageSize);

    List<ReportStatisticsPo> branchView(@Param("query") ReportQuery query, @Param("sortKey") String sortKey,
            @Param("sortDir") String sortDir, @Param("offset") long offset, @Param("pageSize") int pageSize,
            @Param("includeRankings") boolean includeRankings);

    long branchCount(@Param("query") ReportQuery query, @Param("dimension") ReportDimension dimension);

    List<ReportStatisticsPo> branchRankings(@Param("query") ReportQuery query,
            @Param("dimension") ReportDimension dimension);
}
