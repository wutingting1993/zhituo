package com.cmbchina.infrastructure.monitor.dao.mapper;

import com.cmbchina.domain.monitor.model.ErrorType;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 读写 MySQL 中的错误类型配置。 */
@Mapper
public interface ErrorTypeMapper {
    List<ErrorType> list();

    int insert(ErrorType rule);

    int update(ErrorType rule);

    int delete(@Param("id") String id);
}
