package com.cmbchina.infrastructure.monitor.dao.mapper;

import com.cmbchina.domain.monitor.model.ChainAggregate;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 从链路原始事件按维度统计请求。 */
public interface ChainStatisticsMapper {
    List<ChainAggregate> aggregate(@Param("startTime") String startTime, @Param("endTime") String endTime, @Param("expertId") String expertId,
            @Param("finishWindowMinutes") long finishWindowMinutes);
}
