package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.domain.monitor.model.ErrorType;
import com.cmbchina.domain.monitor.support.ErrorTypeSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.cmbchina.infrastructure.monitor.dao.mapper.ErrorTypeMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.SkillRuntimeMapper;
import java.sql.SQLException;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

/** 使用 ClickHouse match 校验表达式。 */
@Component
public class ErrorTypeSupportImpl implements ErrorTypeSupport {
    private static final int CANNOT_COMPILE_REGEXP = 427;

    @Autowired
    private ErrorTypeMapper mapper;
    @Autowired(required = false)
    private SkillRuntimeMapper runtime;

    @Override
    public List<ErrorType> list() {
        try {
            return mapper.list();
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    @Override
    public void save(ErrorType rule, boolean create) {
        try {
            checkAffected(create ? mapper.insert(rule) : mapper.update(rule));
        } catch (DuplicateKeyException error) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "错误类型名称已存在", error);
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    @Override
    public void delete(String id) {
        try {
            checkAffected(mapper.delete(id));
        } catch (DataAccessException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    private void checkAffected(int affected) {
        if (affected == 0) {
            throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "错误类型不存在，请刷新后重试", null);
        }
    }

    @Override
    public boolean matches(String expression, String sample) {
        if (runtime == null) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR);
        }
        try {
            return runtime.matches(expression, sample);
        } catch (DataAccessException error) {
            Throwable cause = error.getCause();
            if (cause instanceof SQLException && ((SQLException) cause).getErrorCode() == CANNOT_COMPILE_REGEXP) {
                throw new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "正则表达式无效，请检查 RE2 语法", error);
            }
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }
}
