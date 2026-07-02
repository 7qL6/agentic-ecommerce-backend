package com.ecommerce.service;

import com.ecommerce.common.TraceContext;
import com.ecommerce.entity.OperationTraceRecord;
import com.ecommerce.model.OperationTraceView;
import com.ecommerce.repository.OperationTraceRecordRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Service
public class OperationTraceService {

    private static final Logger log = LoggerFactory.getLogger(OperationTraceService.class);
    private static final String SPAN_ID_KEY = "spanId";

    private final OperationTraceRecordRepository operationTraceRecordRepository;
    private final ObjectMapper objectMapper;
    private final MeterRegistry meterRegistry;

    public OperationTraceService(
            OperationTraceRecordRepository operationTraceRecordRepository,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {
        this.operationTraceRecordRepository = operationTraceRecordRepository;
        this.objectMapper = objectMapper;
        this.meterRegistry = meterRegistry;
    }

    public <T> T trace(String operationName, String component, Map<String, Object> attributes, Supplier<T> supplier) {
        SpanScope scope = start(operationName, component, attributes);
        try {
            T result = supplier.get();
            scope.success();
            return result;
        } catch (RuntimeException exception) {
            scope.error(exception);
            throw exception;
        }
    }

    public SpanScope start(String operationName, String component, Map<String, Object> attributes) {
        String spanId = UUID.randomUUID().toString();
        String parentSpanId = MDC.get(SPAN_ID_KEY);
        MDC.put(SPAN_ID_KEY, spanId);
        return new SpanScope(spanId, parentSpanId, operationName, component, attributes == null ? Map.of() : attributes, System.nanoTime());
    }

    public List<OperationTraceView> byTraceId(String traceId) {
        return operationTraceRecordRepository.findTop100ByTraceIdOrderByCreatedAtAsc(traceId).stream()
                .map(this::toView)
                .toList();
    }

    public List<OperationTraceView> recent(int limit) {
        int resolvedLimit = limit <= 0 ? 50 : Math.min(limit, 100);
        return operationTraceRecordRepository.findTop100ByOrderByCreatedAtDesc().stream()
                .limit(resolvedLimit)
                .map(this::toView)
                .toList();
    }

    private void record(SpanScope scope, String status, String errorMessage) {
        double latencyMs = (System.nanoTime() - scope.startNanos) / 1_000_000.0;
        try {
            OperationTraceRecord record = new OperationTraceRecord();
            record.setTraceId(TraceContext.currentTraceId());
            record.setSpanId(scope.spanId);
            record.setParentSpanId(scope.parentSpanId);
            record.setOperationName(scope.operationName);
            record.setComponent(scope.component);
            record.setStatus(status);
            record.setLatencyMs(latencyMs);
            record.setAttributesJson(writeJson(scope.attributes));
            record.setErrorMessage(errorMessage);
            record.setCreatedAt(Instant.now());
            operationTraceRecordRepository.save(record);
        } catch (RuntimeException exception) {
            log.debug("Failed to persist operation trace span {}", scope.spanId, exception);
        }
        recordMetrics(scope, status, latencyMs);
    }

    private void recordMetrics(SpanScope scope, String status, double latencyMs) {
        Counter.builder("ecommerce.operation.spans")
                .tag("component", safeTag(scope.component))
                .tag("operation", safeTag(scope.operationName))
                .tag("status", safeTag(status))
                .register(meterRegistry)
                .increment();
        Timer.builder("ecommerce.operation.latency")
                .tag("component", safeTag(scope.component))
                .tag("operation", safeTag(scope.operationName))
                .tag("status", safeTag(status))
                .register(meterRegistry)
                .record((long) (latencyMs * 1_000_000), TimeUnit.NANOSECONDS);
    }

    private OperationTraceView toView(OperationTraceRecord record) {
        return OperationTraceView.builder()
                .traceId(record.getTraceId())
                .spanId(record.getSpanId())
                .parentSpanId(record.getParentSpanId())
                .operationName(record.getOperationName())
                .component(record.getComponent())
                .status(record.getStatus())
                .latencyMs(record.getLatencyMs())
                .attributes(readJson(record.getAttributesJson()))
                .errorMessage(record.getErrorMessage())
                .createdAt(record.getCreatedAt())
                .build();
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value == null ? Map.of() : value);
        } catch (JsonProcessingException exception) {
            return "{}";
        }
    }

    private Map<String, Object> readJson(String json) {
        try {
            return objectMapper.readValue(json == null || json.isBlank() ? "{}" : json, new TypeReference<>() {
            });
        } catch (JsonProcessingException exception) {
            return Map.of();
        }
    }

    private String safeTag(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }

    public final class SpanScope implements AutoCloseable {
        private final String spanId;
        private final String parentSpanId;
        private final String operationName;
        private final String component;
        private final Map<String, Object> attributes;
        private final long startNanos;
        private boolean closed;

        private SpanScope(String spanId, String parentSpanId, String operationName, String component, Map<String, Object> attributes, long startNanos) {
            this.spanId = spanId;
            this.parentSpanId = parentSpanId;
            this.operationName = operationName;
            this.component = component;
            this.attributes = attributes;
            this.startNanos = startNanos;
        }

        public void success() {
            close("SUCCESS", null);
        }

        public void error(RuntimeException exception) {
            close("ERROR", exception.getMessage());
        }

        public void error(Exception exception) {
            close("ERROR", exception.getMessage());
        }

        private void close(String status, String errorMessage) {
            if (closed) {
                return;
            }
            closed = true;
            record(this, status, errorMessage);
            if (parentSpanId == null || parentSpanId.isBlank()) {
                MDC.remove(SPAN_ID_KEY);
            } else {
                MDC.put(SPAN_ID_KEY, parentSpanId);
            }
        }

        @Override
        public void close() {
            success();
        }
    }
}
