package com.cmbchina.domain.monitor.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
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
        private String ruleId;
        private String errorMessage;
        private String errorCode;
        private String expert;
        @JsonProperty("interface")
        private String interfaceText;
        private Cursor cursor;
        private Integer pageSize;
        @JsonIgnore
        private List<String> expertIds;
        @JsonIgnore
        private List<String> interfaceIds;
        @JsonIgnore
        private String eventsUntil;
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
        private String kind;
        private String phase;
        private String outcome;
        private String businessOutcome;
        private String writeOutcome;
        private Long elapsedMillis;
        private Integer httpStatus;
        private String ruleId;
        private Integer queryIndex;
        private String interfaceId;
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
        private String bodyBase64;
    }

    @Value
    public static class NamedId {
        String id;
        String name;
    }

    @Value
    public static class Batch {
        Event start;
        Event finish;
        NamedId expert;
        List<NamedId> interfaces;
        String matchedEventId;
        String errorMessage;
    }

    @Value
    public static class Page {
        List<Batch> items;
        Cursor nextCursor;
    }

    @Value
    public static class Detail {
        Batch batch;
        List<Event> events;
    }
}
