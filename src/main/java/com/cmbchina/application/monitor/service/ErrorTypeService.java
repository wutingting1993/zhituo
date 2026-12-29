package com.cmbchina.application.monitor.service;

import com.cmbchina.application.monitor.api.ErrorTypeApplicationService;
import com.cmbchina.application.monitor.api.dto.ErrorRuleCheck;
import com.cmbchina.application.monitor.api.dto.ErrorTypeRequest;
import com.cmbchina.application.monitor.api.dto.ErrorTypeRow;
import com.cmbchina.domain.monitor.model.ErrorType;
import com.cmbchina.domain.monitor.support.ErrorTypeSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.cmbchina.infrastructure.common.util.CUuid;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** 保存规则前校验正则表达式。 */
@Service
public class ErrorTypeService implements ErrorTypeApplicationService {
    @Autowired
    private ErrorTypeSupport support;

    @Override
    public List<ErrorTypeRow> list() {
        return support.list().stream().map(rule -> ErrorTypeRow.builder().id(rule.getId()).name(rule.getName()).expression(rule.getExpression())
                .priority(rule.getPriority()).enabled(rule.isEnabled()).build()).collect(Collectors.toList());
    }

    @Override
    public String save(ErrorTypeRequest request) {
        String name = request.getName().trim();
        if ("未分类".equals(name)) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "请勿使用系统默认分类名称", null);
        }
        support.matches(request.getExpression(), "");
        boolean create = request.getId() == null;
        String id = create ? CUuid.nextId() : request.getId();
        ErrorType rule = ErrorType.builder().id(id).name(name).expression(request.getExpression()).priority(request.getPriority())
                .enabled(request.getEnabled()).build();
        support.save(rule, create);
        return id;
    }

    @Override
    public void delete(String id) {
        support.delete(id);
    }

    @Override
    public boolean check(ErrorRuleCheck request) {
        String sample = request.getSample() == null ? "" : request.getSample().trim();
        return support.matches(request.getExpression(), sample) && !sample.isEmpty();
    }
}
