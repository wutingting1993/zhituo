package com.cmbchina.adapter.monitor.web;

import com.cmbchina.application.api.dto.Result;
import com.cmbchina.application.monitor.api.SkillRuntimeApplicationService;
import com.cmbchina.application.monitor.api.dto.RuntimeRefreshRequest;
import com.cmbchina.application.monitor.api.dto.SkillRuntimeRequest;
import com.cmbchina.application.monitor.api.dto.SkillRuntimeRow;
import java.util.List;
import javax.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 查询专家请求的技能运行统计。 */
@RestController
public class SkillRuntimeController {
    @Autowired
    private SkillRuntimeApplicationService service;

    /** 按视角查询技能运行情况。 */
    @PostMapping("/api/v1/interface-monitor/skill-runtime")
    public Result<List<SkillRuntimeRow>> statistics(@Valid @RequestBody SkillRuntimeRequest request) {
        return Result.success(service.statistics(request));
    }

    /** 同步刷新当前分片，返回已提交的检查点时间。 */
    @PostMapping("/api/v1/interface-monitor/skill-runtime/refresh")
    public Result<String> refresh(@Valid @RequestBody(required = false) RuntimeRefreshRequest request) {
        return Result.success(service.refresh(request));
    }
}
