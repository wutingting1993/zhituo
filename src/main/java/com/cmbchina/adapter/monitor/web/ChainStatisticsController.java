package com.cmbchina.adapter.monitor.web;

import com.cmbchina.application.api.dto.Result;
import com.cmbchina.application.monitor.api.ChainStatisticsApplicationService;
import com.cmbchina.application.monitor.api.dto.ChainStatisticsRequest;
import com.cmbchina.application.monitor.api.dto.ChainStatisticsResponse;
import javax.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 查询专家请求的端到端链路统计。 */
@RestController
public class ChainStatisticsController {
    @Autowired
    private ChainStatisticsApplicationService service;

    /** 获取整体、分钟、专家和配置接口维度的链路统计。 */
    @PostMapping("/api/v1/interface-monitor/chain-statistics")
    public Result<ChainStatisticsResponse> statistics(@Valid @RequestBody ChainStatisticsRequest request) {
        return Result.success(service.statistics(request));
    }
}
