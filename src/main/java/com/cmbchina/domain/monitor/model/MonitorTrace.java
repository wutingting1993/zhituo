package com.cmbchina.domain.monitor.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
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
        private boolean chainMode;
        private String timeMode;
        private String duration;
        private String startTime;
        private String endTime;
        private String traceId;
        private String batchId;
        private String errorMessage;
        private String keyword;
        private List<String> statuses;
        private String dataType;
        @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
        private List<String> chainType;
        private BigDecimal minElapsedSeconds;
        private BigDecimal minBatchElapsedSeconds;
        private List<String> cacheStatuses;
        private String expert;
        private String expertId;
        private boolean unattributedOnly;
        private List<String> bbkIds;
        private String sapId;
        @JsonProperty("interface")
        private String interfaceText;
        private String interfaceId;
        private String workflowId;
        private Integer pageNumber;
        private Integer pageSize;
        @JsonIgnore
        private List<String> expertIds;
        @JsonIgnore
        private List<String> interfaceIds;
        @JsonIgnore
        private Long minElapsedMillis;
        @JsonIgnore
        private Long minBatchElapsedMillis;
        @JsonIgnore
        private long finishWindowMinutes;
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
        private boolean chainMode;
        private String traceId;
        private String startedAt;
        private String batchId;
        private String attemptId;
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
        private String bbkId;
        private String bbkName;
        private String sapId;
        @JsonIgnore
        private String attributedAgentId;
        @JsonIgnore
        private String rootEndText;
        @JsonIgnore
        private String anchorDay;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String rootStatus;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String dataType;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String chainType;
        @JsonIgnore
        private String rootFinishId;
        @JsonIgnore
        private String rootErrorMessage;
        @JsonIgnore
        private Long rootElapsed;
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
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String parentAttemptId;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String nodeId;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String nodeName;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String startedAt;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private String snapshotDate;
        private String cacheResult;
        private Long tokens;
        private String taskType;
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

    /** 以列表选中的批量入口为锚点定位链路事件。 */
    @Value
    @Builder
    public static class TimelineWindow {
        String batchId;
        String traceId;
        String anchorDay;
        String engineFrom;
        String externalFrom;
        String to;
    }

    /** 链路中可查询到的阶段时间范围。 */
    @Getter
    @Setter
    public static class TimeRange {
        @JsonIgnore
        private String batchId;
        private String startedAt;
        private String endedAt;
        private long elapsedMillis;
    }

    /** 当前页每条链路的汇总，不包含调用明细。 */
    @Getter
    @Setter
    public static class ChainSummary {
        private String batchId;
        private String traceId;
        private long batchCallCount;
        private Long batchElapsedMillis;
        private long interfaceCount;
        private boolean hit;
        private boolean miss;
        private boolean readError;
        private String matchedEventId;
        private String errorMessage;
    }

    /** 单次批量 HTTP 调用，缺失的耗时不按零计算。 */
    @Value
    @Builder(toBuilder = true)
    public static class BatchCall {
        String eventId;
        String attemptId;
        Integer interfaceCount;
        String startedAt;
        String endedAt;
        String status;
        Long elapsedMillis;
    }

    @Value
    @Builder(toBuilder = true)
    public static class Batch {
        Event start;
        Event finish;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Long batchCallCount;
        Long batchElapsedMillis;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Long interfaceCount;
        TimeRange timeRange;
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
