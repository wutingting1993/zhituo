package com.cmbchina.infrastructure.monitor.dao.mapper;

import com.cmbchina.domain.monitor.model.RuntimeFilter;
import com.cmbchina.domain.monitor.model.RuntimeAggregate;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 按选定维度查询技能运行指标。 */
public interface SkillRuntimeMapper {
    boolean matches(@Param("expression") String expression, @Param("sample") String sample);

    List<RuntimeAggregate> query(RuntimeFilter filter);
}
