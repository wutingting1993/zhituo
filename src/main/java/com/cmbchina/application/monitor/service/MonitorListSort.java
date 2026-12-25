package com.cmbchina.application.monitor.service;

import com.cmbchina.application.monitor.api.dto.MonitorBatchMetricResponse;
import com.cmbchina.application.monitor.api.dto.MonitorItemResponse;
import com.cmbchina.application.monitor.api.dto.MonitorMetricsResponse;
import com.cmbchina.application.monitor.api.dto.MonitorQuery;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** 以列表响应中的原始数值排序，避免展示舍入影响顺序。 */
final class MonitorListSort {
    private static final String STARTED_COUNT = "started_count";
    private static final String EXECUTION = "execution";
    private static final String DOWNSTREAM = "downstream";
    private static final String LEGACY_UPSTREAM = "upstream";
    private static final String DOWNSTREAM_P95_MILLIS = "downstream_p95_millis";
    private static final String ASC = "asc";
    private static final String DESC = "desc";
    private static final Map<String, Function<MonitorMetricsResponse, Number>> EXECUTION_METRICS = ImmutableMap
            .<String, Function<MonitorMetricsResponse, Number>>builder().put(STARTED_COUNT, MonitorMetricsResponse::getStartedCount)
            .put("expert_count", MonitorMetricsResponse::getExpertCount).put("active_second_p95_qps", MonitorMetricsResponse::getActiveSecondP95Qps)
            .put("active_second_p95_success_tps", MonitorMetricsResponse::getActiveSecondP95SuccessTps)
            .put("peak_qps", MonitorMetricsResponse::getPeakQps).put("error_rate", MonitorMetricsResponse::getErrorRate)
            .put("p95_millis", MonitorMetricsResponse::getP95Millis).put("cache_hit_rate", MonitorMetricsResponse::getCacheHitRate).build();
    private static final Set<String> INTERFACE_METRICS = ImmutableSet.<String>builder().addAll(EXECUTION_METRICS.keySet()).add(DOWNSTREAM_P95_MILLIS)
            .build();
    private static final String BATCH_STARTED_COUNT = "batch_started_count";
    private static final Map<String, Function<MonitorBatchMetricResponse, Number>> BATCH_METRICS = ImmutableMap
            .<String, Function<MonitorBatchMetricResponse, Number>>builder().put(BATCH_STARTED_COUNT, MonitorBatchMetricResponse::getStartedCount)
            .put("batch_success_rate", MonitorListSort::successRate).put("batch_average_millis", MonitorBatchMetricResponse::getAverageMillis)
            .put("batch_p95_millis", MonitorBatchMetricResponse::getP95Millis).put("batch_qps", MonitorBatchMetricResponse::getQps)
            .put("batch_success_tps", MonitorBatchMetricResponse::getSuccessTps).build();
    private static final String SHARE = "share";
    private static final Set<String> COMPARISON_METRICS = ImmutableSet.of(STARTED_COUNT, SHARE, "active_second_p95_qps",
            "active_second_p95_success_tps", "peak_qps", "error_rate");

    private MonitorListSort() {
    }

    static Comparator<MonitorItemResponse> interfaces(MonitorQuery request) {
        String key = key(request, STARTED_COUNT, INTERFACE_METRICS);
        rejectScope(request);
        if (DOWNSTREAM_P95_MILLIS.equals(key)) {
            return order(MonitorMetricsResponse::getP95Millis, MonitorItemResponse::getDownstream, request);
        }
        return order(EXECUTION_METRICS.get(key), MonitorItemResponse::getExecution, request);
    }

    static Comparator<MonitorItemResponse> experts(MonitorQuery request) {
        String key = key(request, BATCH_STARTED_COUNT, BATCH_METRICS.keySet());
        rejectScope(request);
        return order(BATCH_METRICS.get(key), MonitorItemResponse::getBatch, request);
    }

    static Comparator<MonitorItemResponse> comparison(MonitorQuery request) {
        String key = key(request, STARTED_COUNT, COMPARISON_METRICS);
        String scope = request.getSortScope();
        if (scope != null && !EXECUTION.equals(scope) && !DOWNSTREAM.equals(scope) && !LEGACY_UPSTREAM.equals(scope)) {
            throw invalidSort();
        }
        // 同一口径的占比共享分母，按次数即可得到相同顺序。
        return order(EXECUTION_METRICS.get(SHARE.equals(key) ? STARTED_COUNT : key),
                DOWNSTREAM.equals(scope) || LEGACY_UPSTREAM.equals(scope) ? MonitorItemResponse::getDownstream : MonitorItemResponse::getExecution,
                request);
    }

    private static String key(MonitorQuery request, String fallback, Set<String> allowed) {
        String key = request.getSortBy();
        String direction = request.getSortDirection();
        if (key == null && direction == null) {
            return fallback;
        }
        if (!allowed.contains(key) || (!ASC.equals(direction) && !DESC.equals(direction))) {
            throw invalidSort();
        }
        return key;
    }

    private static void rejectScope(MonitorQuery request) {
        if (request.getSortScope() != null) {
            throw invalidSort();
        }
    }

    private static <T> Comparator<MonitorItemResponse> order(Function<T, Number> metric, Function<MonitorItemResponse, T> scope,
            MonitorQuery request) {
        Comparator<Number> numeric = MonitorListSort::compareNumbers;
        Comparator<Number> values = Comparator.nullsLast(ASC.equals(request.getSortDirection()) ? numeric : numeric.reversed());
        return Comparator.<MonitorItemResponse, Number>comparing(item -> {
            T metrics = scope.apply(item);
            return metrics == null ? null : metric.apply(metrics);
        }, values).thenComparing(MonitorItemResponse::getName).thenComparing(MonitorItemResponse::getKey);
    }

    private static int compareNumbers(Number left, Number right) {
        return left instanceof Long && right instanceof Long
                ? Long.compare(left.longValue(), right.longValue())
                : Double.compare(left.doubleValue(), right.doubleValue());
    }

    private static Double successRate(MonitorBatchMetricResponse batch) {
        return batch.getCompletedCount() == 0 ? null : (double) batch.getSuccessCount() / batch.getCompletedCount();
    }

    private static BusinessException invalidSort() {
        return new BusinessException(ResponseEnum.VALIDATION_ERROR.getCode(), "排序字段、方向或口径无效", null);
    }
}
