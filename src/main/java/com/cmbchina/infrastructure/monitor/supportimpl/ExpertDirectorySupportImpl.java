package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.domain.monitor.model.ExpertDirectory;
import com.cmbchina.domain.monitor.model.ExpertDirectory.Entry;
import com.cmbchina.domain.monitor.support.ExpertDirectorySupport;
import com.cmbchina.infrastructure.monitor.client.dto.ExpertCatalogRecord;
import com.cmbchina.infrastructure.monitor.client.dto.ExpertCatalogResponse;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Lists;
import java.util.Comparator;
import java.util.List;
import javax.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/** 每次按需调用全量专家接口，并在单次业务请求内提供名称索引。 */
@Component
public class ExpertDirectorySupportImpl implements ExpertDirectorySupport {
    private static final String EXPERTS_PATH = "/api/expert-tasks/all";
    private static final String USER_HEADER = "x-user-id";
    private static final String USER_ID = "admin";
    private static final ImmutableMap<String, Integer> STATUS_ORDER = ImmutableMap.of("PUBLISHED", 0, "UNPUBLISHED", 1, "PUBLISHING", 1, "OFFLINEING",
            2, "INACTIVE", 3);

    @Autowired
    private RestTemplateBuilder restTemplateBuilder;

    @Value("${app.monitor.expert-service-base-url:}")
    private String baseUrl;

    private RestTemplate restTemplate;

    /** 复用 Spring Boot 的 HTTP 客户端配置。 */
    @PostConstruct
    public void initialize() {
        restTemplate = restTemplateBuilder.build();
    }

    @Override
    public ExpertDirectory load() {
        if (!StringUtils.hasText(baseUrl)) {
            throw new DataRetrievalFailureException("专家服务地址未配置");
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(USER_HEADER, USER_ID);
            ResponseEntity<ExpertCatalogResponse> result = restTemplate.exchange(serviceUrl(), HttpMethod.GET, new HttpEntity<>(headers),
                    ExpertCatalogResponse.class);
            ExpertCatalogResponse response = result.getBody();
            if (response == null || response.getExperts() == null) {
                throw new DataRetrievalFailureException("专家列表响应为空");
            }
            List<Entry> entries = Lists.newArrayList();
            for (ExpertCatalogRecord record : response.getExperts()) {
                if (record == null || !StringUtils.hasText(record.getAgentId())) {
                    continue;
                }
                entries.add(Entry.builder().agentId(record.getAgentId()).taskId(record.getTaskId()).expertName(normalize(record.getExpertName()))
                        .visibilityStatus(record.getVisibilityStatus()).versionNo(record.getVersionNo()).versionId(record.getVersionId())
                        .creatorName(normalize(record.getCreatorName())).creatorId(record.getCreatorId()).build());
            }
            entries.sort(Comparator.comparingInt((Entry entry) -> STATUS_ORDER.getOrDefault(entry.getVisibilityStatus(), Integer.MAX_VALUE))
                    .thenComparing(Entry::getTaskId, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Entry::getAgentId));
            return new ExpertDirectory(entries);
        } catch (RestClientException error) {
            throw new DataRetrievalFailureException("专家列表接口调用失败", error);
        }
    }

    private String serviceUrl() {
        String value = baseUrl.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value + EXPERTS_PATH;
    }

    private String normalize(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

}
