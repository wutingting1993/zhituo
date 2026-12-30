package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.domain.monitor.model.RuntimeAggregate;
import com.cmbchina.domain.monitor.model.RuntimeFilter;
import com.cmbchina.domain.monitor.support.SkillRuntimeSupport;
import com.cmbchina.infrastructure.monitor.dao.mapper.SkillRuntimeMapper;
import java.util.Arrays;
import java.util.List;
import javax.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 从 ClickHouse 读取链路聚合结果。 */
@Component
@ConditionalOnProperty(name = "app.monitor.mock-enabled", havingValue = "false", matchIfMissing = true)
public class SkillRuntimeSupportImpl implements SkillRuntimeSupport {
    @Autowired
    private SkillRuntimeMapper mapper;

    @Value("${app.monitor.runtime-source:legacy}")
    private String runtimeSource;

    @PostConstruct
    void validateSource() {
        if (!Arrays.asList("legacy", "raw", "detail").contains(runtimeSource)) {
            throw new IllegalStateException("技能查询来源仅支持 legacy、raw 或 detail");
        }
    }

    @Override
    public List<RuntimeAggregate> query(RuntimeFilter filter) {
        return mapper.query(filter.toBuilder().runtimeSource(runtimeSource).build());
    }
}
