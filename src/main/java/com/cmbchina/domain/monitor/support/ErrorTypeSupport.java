package com.cmbchina.domain.monitor.support;

import com.cmbchina.domain.monitor.model.ErrorType;
import java.util.List;

/** 错误类型持久化和规则校验。 */
public interface ErrorTypeSupport {
    List<ErrorType> list();

    void save(ErrorType rule, boolean create);

    void delete(String id);

    boolean matches(String expression, String sample);
}
