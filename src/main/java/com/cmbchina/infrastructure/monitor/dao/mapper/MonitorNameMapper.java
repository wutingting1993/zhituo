package com.cmbchina.infrastructure.monitor.dao.mapper;

import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.google.common.collect.Maps;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 查询合并库中的接口与专家名称。 */
@Mapper
public interface MonitorNameMapper {

    /** 批量查询接口标识和名称。 */
    List<MonitorNameRecord> findInterfaces(@Param("ids") Set<String> ids);

    /** 批量查询接口当前发布地址。 */
    List<MonitorNameRecord> findPublishedAddresses(@Param("ids") Set<String> ids);

    /** 批量查询专家标识和名称。 */
    List<MonitorNameRecord> findExperts(@Param("ids") Set<String> ids);

    /** 按配置标识补齐名称和创建人。 */
    default Map<String, NamedId> findNames(boolean interfaceGroup, Set<String> ids) {
        Map<String, NamedId> names = Maps.newHashMap();
        if (ids.isEmpty()) {
            return names;
        }
        List<MonitorNameRecord> records = interfaceGroup ? findInterfaces(ids) : findExperts(ids);
        for (MonitorNameRecord record : records) {
            String name = record.getName();
            names.putIfAbsent(record.getId(),
                    new NamedId(record.getId(), name == null || name.isEmpty() ? null : name, record.getOwnerId(), record.getOwnerName()));
        }
        return names;
    }

    List<String> findExpertIds(@Param("term") String term);

    List<String> findInterfaceIds(@Param("term") String term);

    List<MonitorNameRecord> findSuggestions(@Param("kind") String kind, @Param("term") String term);

    /** 查询接口当前已发布版本的缓存开关。 */
    Boolean findCacheEnabled(@Param("interfaceId") String interfaceId);
}
