package com.cmbchina.domain.report.support;
import com.cmbchina.domain.report.model.ReportOrganization;
import com.cmbchina.domain.report.model.ReportQuery;
import java.util.List;
import java.util.Map;
/** 报表分批读取契约。 */
public interface ReportDataSupport {
    /** 返回固定维度的统计汇总，不读取客户明细。 */
    List<com.cmbchina.domain.report.model.ReportAggregate> aggregates(ReportQuery query, com.cmbchina.domain.report.model.ReportDimension dimension);

    /** 并行读取多个维度；includeTotalActions为false时仅总体省略行为计数，分组行为计数仍完整读取。 */
    Map<com.cmbchina.domain.report.model.ReportDimension, List<com.cmbchina.domain.report.model.ReportAggregate>> aggregateDimensions(
            ReportQuery query, List<com.cmbchina.domain.report.model.ReportDimension> dimensions, boolean includeTotalActions);

    /** 在数据库按完整统计排序后分页。 */
    com.cmbchina.domain.report.model.ReportBranchPage branchPage(ReportQuery query, String sortKey, String sortDir,
            int pageNo, int pageSize, boolean includeRankings);

    /** 返回客户经理对应的技能展示选项。 */
    List<com.cmbchina.domain.report.model.ReportAggregate> aggregateOptions(ReportQuery query,
            com.cmbchina.domain.report.model.ReportDimension dimension);

    /** 聚合顶部统计。 */
    com.cmbchina.domain.report.model.ReportStatistics summarize(ReportQuery query);

    /** 直接读取人员表去重后的机构。 */
    List<ReportOrganization> findFilterOrganizations();

    /** 按规划所属分支行查询技能，未选机构时查询全部技能。 */
    List<com.cmbchina.domain.report.model.ReportSkillOption> findFilterSkills(String bbkId, String orgId);

    /** 读取全部实际非空等级。 */
    List<String> findFilterLevels();

    /** 从当前 CK 查询范围获取下钻分支行的展示名称。 */
    ReportOrganization findOrganization(ReportQuery query);
}
