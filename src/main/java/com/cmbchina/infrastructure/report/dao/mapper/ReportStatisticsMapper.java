package com.cmbchina.infrastructure.report.dao.mapper;

import com.cmbchina.domain.report.model.ReportDimension;
import com.cmbchina.domain.report.model.ReportQuery;
import com.cmbchina.infrastructure.report.dao.po.ReportStatisticsPo;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 当前报表页面的排程、推荐及行为统计查询。 */
@Mapper
public interface ReportStatisticsMapper {
    List<ReportStatisticsPo> scheduleStats(@Param("query") ReportQuery query,
            @Param("dimension") ReportDimension dimension);

    List<ReportStatisticsPo> coverageStats(@Param("query") ReportQuery query);

    List<ReportStatisticsPo> resultStats(@Param("query") ReportQuery query,
            @Param("dimension") ReportDimension dimension);

    List<ReportStatisticsPo> actionStats(@Param("query") ReportQuery query,
            @Param("dimension") ReportDimension dimension);

    List<ReportStatisticsPo> aggregateOptions(@Param("query") ReportQuery query,
            @Param("dimension") ReportDimension dimension);
}
