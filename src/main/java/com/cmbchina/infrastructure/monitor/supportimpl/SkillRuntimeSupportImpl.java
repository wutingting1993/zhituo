package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.domain.monitor.model.RuntimeAggregate;
import com.cmbchina.domain.monitor.model.RuntimeFilter;
import com.cmbchina.domain.monitor.support.SkillRuntimeSupport;
import com.cmbchina.infrastructure.monitor.dao.mapper.SkillRuntimeMapper;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 从 ClickHouse 读取链路聚合结果。 */
@Component
public class SkillRuntimeSupportImpl implements SkillRuntimeSupport {
    @Autowired
    private SkillRuntimeMapper mapper;

    @Override
    public List<RuntimeAggregate> query(RuntimeFilter filter) {
        return mapper.query(filter);
    }
}
