package com.cmbchina.adapter.monitor.web;

import com.cmbchina.application.api.dto.Result;
import com.cmbchina.application.monitor.api.ErrorTypeApplicationService;
import com.cmbchina.application.monitor.api.dto.ErrorRuleCheck;
import com.cmbchina.application.monitor.api.dto.ErrorTypeId;
import com.cmbchina.application.monitor.api.dto.ErrorTypeRequest;
import com.cmbchina.application.monitor.api.dto.ErrorTypeRow;
import java.util.List;
import javax.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 技能运行错误类型管理。 */
@RestController
@RequestMapping("/api/v1/interface-monitor/error-types")
public class ErrorTypeController {
    @Autowired
    private ErrorTypeApplicationService service;

    @PostMapping("/list")
    public Result<List<ErrorTypeRow>> list() {
        return Result.success(service.list());
    }

    @PostMapping("/save")
    public Result<String> save(@Valid @RequestBody ErrorTypeRequest request) {
        return Result.success(service.save(request));
    }

    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody ErrorTypeId request) {
        service.delete(request.getId());
        return Result.success(null);
    }

    @PostMapping("/check")
    public Result<Boolean> check(@Valid @RequestBody ErrorRuleCheck request) {
        return Result.success(service.check(request));
    }
}
