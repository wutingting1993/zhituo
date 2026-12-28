package com.cmbchina.infrastructure.report.dao.mapper;

import com.cmbchina.domain.report.model.ReportQuery;
import com.cmbchina.infrastructure.report.dao.po.ContactTraceContactPo;
import com.cmbchina.infrastructure.report.dao.po.ContactTraceEvidencePo;
import com.cmbchina.infrastructure.report.dao.po.ContactTraceSkillQueryPo;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 两表按日独立查询，两组技能合并读取后在内存匹配。 */
public interface ContactTraceMapper {
    List<ContactTraceContactPo> contacts(@Param("query") ReportQuery query, @Param("day") LocalDate day, @Param("limit") int limit);

    List<ContactTraceEvidencePo> recommendations(@Param("query") ContactTraceSkillQueryPo query);

    List<ContactTraceEvidencePo> clicks(@Param("query") ContactTraceSkillQueryPo query);
}
