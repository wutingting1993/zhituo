package com.cmbchina.infrastructure.monitor.dao.mapper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/** 在 ClickHouse 文本列与 HTTP 多值头部之间转换。 */
public class MonitorHeadersTypeHandler extends BaseTypeHandler<Map<String, List<String>>> {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, List<String>>> TYPE = new TypeReference<Map<String, List<String>>>() {
    };

    @Override
    public void setNonNullParameter(PreparedStatement statement, int index, Map<String, List<String>> headers, JdbcType jdbcType)
            throws SQLException {
        try {
            statement.setString(index, MAPPER.writeValueAsString(headers));
        } catch (JsonProcessingException error) {
            throw new SQLException("无法编码 HTTP 头部", error);
        }
    }

    @Override
    public Map<String, List<String>> getNullableResult(ResultSet result, String column) throws SQLException {
        return decode(result.getString(column));
    }

    @Override
    public Map<String, List<String>> getNullableResult(ResultSet result, int index) throws SQLException {
        return decode(result.getString(index));
    }

    @Override
    public Map<String, List<String>> getNullableResult(CallableStatement statement, int index) throws SQLException {
        return decode(statement.getString(index));
    }

    private static Map<String, List<String>> decode(String value) {
        if (value == null) {
            return null;
        }
        try {
            return MAPPER.readValue(value, TYPE);
        } catch (JsonProcessingException error) {
            throw new IllegalArgumentException("无法解析 HTTP 头部", error);
        }
    }
}
