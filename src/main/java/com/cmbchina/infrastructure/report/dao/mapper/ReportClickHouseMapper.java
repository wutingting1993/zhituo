package com.cmbchina.infrastructure.report.dao.mapper;

import com.cmbchina.domain.report.model.ReportDimension;
import com.cmbchina.domain.report.model.ReportQuery;
import com.cmbchina.infrastructure.report.dao.po.ReportOrganizationPo;
import com.cmbchina.infrastructure.report.dao.po.ReportStatisticsPo;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** PlanReportNext 页面事实数据的 ClickHouse 查询。 */
public interface ReportClickHouseMapper {
    List<ReportStatisticsPo> aggregateStats(@Param("query") ReportQuery query, @Param("dimension") ReportDimension dimension,
            @Param("includeActions") boolean includeActions);

    ReportStatisticsPo summaryStats(@Param("query") ReportQuery query);

    List<ReportStatisticsPo> aggregateOptions(@Param("query") ReportQuery query, @Param("dimension") ReportDimension dimension);

    List<ReportStatisticsPo> branchPage(@Param("query") ReportQuery query, @Param("sortKey") String sortKey,
            @Param("sortDir") String sortDir, @Param("offset") long offset, @Param("pageSize") int pageSize);

    long branchCount(@Param("query") ReportQuery query);

    List<ReportStatisticsPo> branchRankings(@Param("query") ReportQuery query);

    ReportOrganizationPo organization(@Param("query") ReportQuery query);
}
