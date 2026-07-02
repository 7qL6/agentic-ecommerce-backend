package com.ecommerce.service;

import com.ecommerce.common.RequestTracingFilter;
import com.ecommerce.entity.OperationTraceRecord;
import com.ecommerce.repository.OperationTraceRecordRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OperationTraceServiceTest {

    private final OperationTraceRecordRepository repository = mock(OperationTraceRecordRepository.class);
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final OperationTraceService operationTraceService = new OperationTraceService(repository, new ObjectMapper(), meterRegistry);

    @AfterEach
    void tearDown() {
        MDC.clear();
        meterRegistry.clear();
    }

    @Test
    void shouldPersistSuccessfulSpanAndRecordMetrics() {
        when(repository.save(any(OperationTraceRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));
        MDC.put(RequestTracingFilter.REQUEST_ID_KEY, "trace-123");

        String result = operationTraceService.trace("rag.query", "rag", Map.of("topK", 3), () -> "ok");

        ArgumentCaptor<OperationTraceRecord> captor = ArgumentCaptor.forClass(OperationTraceRecord.class);
        verify(repository).save(captor.capture());
        OperationTraceRecord record = captor.getValue();

        assertThat(result).isEqualTo("ok");
        assertThat(record.getTraceId()).isEqualTo("trace-123");
        assertThat(record.getOperationName()).isEqualTo("rag.query");
        assertThat(record.getComponent()).isEqualTo("rag");
        assertThat(record.getStatus()).isEqualTo("SUCCESS");
        assertThat(record.getAttributesJson()).contains("\"topK\":3");
        assertThat(record.getLatencyMs()).isGreaterThanOrEqualTo(0);
        assertThat(meterRegistry.counter(
                "ecommerce.operation.spans",
                "component", "rag",
                "operation", "rag.query",
                "status", "SUCCESS").count()).isEqualTo(1);
        assertThat(meterRegistry.timer(
                "ecommerce.operation.latency",
                "component", "rag",
                "operation", "rag.query",
                "status", "SUCCESS").count()).isEqualTo(1);
    }

    @Test
    void shouldPersistErrorSpanAndRecordMetrics() {
        when(repository.save(any(OperationTraceRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertThatThrownBy(() -> operationTraceService.trace("mcp.tool.execute", "mcp", Map.of("toolName", "mcp_order_lookup"), () -> {
            throw new IllegalStateException("denied");
        })).isInstanceOf(IllegalStateException.class);

        ArgumentCaptor<OperationTraceRecord> captor = ArgumentCaptor.forClass(OperationTraceRecord.class);
        verify(repository).save(captor.capture());
        OperationTraceRecord record = captor.getValue();

        assertThat(record.getOperationName()).isEqualTo("mcp.tool.execute");
        assertThat(record.getComponent()).isEqualTo("mcp");
        assertThat(record.getStatus()).isEqualTo("ERROR");
        assertThat(record.getErrorMessage()).isEqualTo("denied");
        assertThat(meterRegistry.counter(
                "ecommerce.operation.spans",
                "component", "mcp",
                "operation", "mcp.tool.execute",
                "status", "ERROR").count()).isEqualTo(1);
    }

    @Test
    void shouldRecordMetricsEvenWhenPersistenceFails() {
        when(repository.save(any(OperationTraceRecord.class))).thenThrow(new IllegalStateException("db unavailable"));

        operationTraceService.trace("http.request", "http", Map.of("path", "/api/v1/health"), () -> "ok");

        verify(repository, times(1)).save(any(OperationTraceRecord.class));
        assertThat(meterRegistry.counter(
                "ecommerce.operation.spans",
                "component", "http",
                "operation", "http.request",
                "status", "SUCCESS").count()).isEqualTo(1);
    }
}
