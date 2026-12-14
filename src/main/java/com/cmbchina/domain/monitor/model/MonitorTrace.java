package com.cmbchina.domain.monitor.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.Value;

/** 请求追踪的检索条件、阶段明细及批次视图。 */
public final class MonitorTrace {
    private MonitorTrace() {
    }

    @Getter
    @Setter
    public static class Query {
        private String startTime;
        private String endTime;
        private String traceId;
        private String batchId;
        private String errorMessage;
        private String keyword;
        private List<String> statuses;
        private List<String> cacheStatuses;
        private String expert;
        private String expertId;
        @JsonProperty("interface")
        private String interfaceText;
        private String interfaceId;
        private Integer pageNumber;
        private Integer pageSize;
        @JsonIgnore
        private List<String> expertIds;
        @JsonIgnore
        private List<String> interfaceIds;
        @JsonIgnore
        private String eventsUntil;
        @JsonIgnore
        private long offset;
    }

    @Getter
    @Setter
    public static class SuggestionQuery {
        private String kind;
        private String term;
    }

    @Getter
    @Setter
    public static class Cursor {
        private String startedAt;
        private String batchId;
    }

    @Getter
    @Setter
    public static class Event {
        private String eventId;
        private String batchId;
        private String occurredAt;
        private String traceId;
        private String entrypoint;
        private String agentId;
        private String agentVersion;
        @JsonIgnore
        private String attributedAgentId;
        private String kind;
        private String phase;
        private String outcome;
        private String businessOutcome;
        private String writeOutcome;
        private Long elapsedMillis;
        private Integer httpStatus;
        private String interfaceId;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String ruleId;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private Integer queryIndex;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String ruleInterfaceName;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String interfaceAddress;
        private String executionId;
        private String attemptId;
        private String cacheResult;
        private String errorCode;
        private String errorMessage;
    }

    @Getter
    @Setter
    public static class PayloadQuery {
        private String batchDate;
        private String batchId;
        private String nodeKind;
        private String attemptId;
    }

    @Getter
    @Setter
    public static class Payload {
        private String direction;
        private String bodyStatus;
        private String contentType;
        private Long byteCount;
        private String body;
        private String requestUrl;
        private Map<String, List<String>> requestHeaders;
        private Map<String, List<String>> responseHeaders;
    }

    @Value
    @AllArgsConstructor
    public static class NamedId {
        String id;
        String name;
        String ownerId;
        String ownerName;

        public NamedId(String id, String name) {
            this(id, name, null, null);
        }
    }

    @Value
    @Builder
    public static class Batch {
        Event start;
        Event finish;
        NamedId expert;
        List<NamedId> interfaces;
        List<String> cacheStatuses;
        String matchedEventId;
        String errorMessage;
    }

    @Value
    public static class Page {
        List<Batch> items;
        long total;
        int pageNumber;
    }

    @Value
    public static class Detail {
        Batch batch;
        List<Event> events;
    }
}
