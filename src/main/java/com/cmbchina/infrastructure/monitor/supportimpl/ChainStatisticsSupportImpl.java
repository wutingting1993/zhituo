package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.domain.monitor.model.ChainAggregate;
import com.cmbchina.domain.monitor.support.ChainStatisticsSupport;
import com.cmbchina.infrastructure.monitor.dao.mapper.ChainStatisticsMapper;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 从 ClickHouse 读取链路聚合结果。 */
@Component
@ConditionalOnProperty(name = "app.monitor.mock-enabled", havingValue = "false", matchIfMissing = true)
public class ChainStatisticsSupportImpl implements ChainStatisticsSupport {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS");

    @Autowired
    private ChainStatisticsMapper mapper;

    @Value("${app.monitor.trace-finish-window-minutes}")
    private long finishWindowMinutes;

    @Override
    public List<ChainAggregate> aggregate(String startTime, String endTime, String expertId) {
        LocalDateTime eventsUntil = LocalDateTime.parse(endTime, TIME).plusMinutes(finishWindowMinutes);
        return mapper.aggregate(startTime, endTime, expertId, TIME.format(eventsUntil));
    }
}
