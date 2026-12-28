package com.cmbchina.domain.monitor.model;

import com.cmbchina.domain.monitor.model.MonitorTrace.NamedId;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Builder;
import lombok.Getter;

/** 单次专家列表调用得到的完整目录，仅在当前业务请求内复用。 */
@Getter
public final class ExpertDirectory {
    private final List<Entry> entries;
    private final Map<String, NamedId> names;

    /** 按专家标识建立只读名称索引。 */
    public ExpertDirectory(List<Entry> entries) {
        this.entries = ImmutableList.copyOf(entries);
        Map<String, NamedId> index = Maps.newLinkedHashMap();
        for (Entry entry : entries) {
            index.putIfAbsent(entry.getAgentId(),
                    new NamedId(entry.getAgentId(), entry.getExpertName(), entry.getCreatorId(), entry.getCreatorName()));
        }
        names = ImmutableMap.copyOf(index);
    }

    /** 返回指定专家的名称和负责人，不暴露内部索引。 */
    public Map<String, NamedId> find(Set<String> ids) {
        Map<String, NamedId> result = Maps.newHashMap();
        for (String id : ids) {
            NamedId value = names.get(id);
            if (value != null) {
                result.put(id, value);
            }
        }
        return result;
    }

    /** 按名称或标识检索当前目录，保持目录状态排序。 */
    public List<NamedId> suggestions(String term, int limit) {
        String keyword = term == null ? null : term.toLowerCase(Locale.ROOT);
        return entries.stream()
                .filter(entry -> keyword == null || entry.getAgentId().toLowerCase(Locale.ROOT).contains(keyword)
                        || (entry.getExpertName() != null && entry.getExpertName().toLowerCase(Locale.ROOT).contains(keyword)))
                .limit(limit).map(entry -> names.get(entry.getAgentId())).collect(Collectors.toCollection(Lists::newArrayList));
    }

    /** 外部专家目录中的单条业务专家。 */
    @Getter
    @Builder
    public static class Entry {
        private String agentId;
        private String taskId;
        private String expertName;
        private String visibilityStatus;
        private Integer versionNo;
        private Long versionId;
        private String creatorName;
        private String creatorId;
    }
}
