package com.ecommerce.service;

import com.ecommerce.entity.ToolAuditRecord;
import com.ecommerce.model.ToolAuditView;
import com.ecommerce.repository.ToolAuditRecordRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ToolAuditServiceTest {

    private final ToolAuditRecordRepository repository = mock(ToolAuditRecordRepository.class);
    private final ToolAuditService toolAuditService = new ToolAuditService(repository, new ObjectMapper(), "password,secret,token,apiKey,authorization", 1200);

    @Test
    void shouldKeepInMemoryAuditWhenPersistenceFails() {
        when(repository.save(any(ToolAuditRecord.class))).thenThrow(new IllegalStateException("db unavailable"));

        assertThatCode(() -> toolAuditService.record(
                "mcp_order_lookup",
                "mcp",
                "SUCCESS",
                "ALLOW",
                "matched",
                Map.of("orderId", "O-1"),
                Map.of("status", "ok"),
                12.3
        )).doesNotThrowAnyException();

        List<ToolAuditView> recent = toolAuditService.recent(10);
        assertThat(recent).hasSize(1);
        assertThat(recent.get(0).getToolName()).isEqualTo("mcp_order_lookup");
        assertThat(recent.get(0).getStatus()).isEqualTo("SUCCESS");
    }

    @Test
    void shouldFallbackToInMemoryBufferWhenPersistedLookupFails() {
        when(repository.findTop100ByOrderByCreatedAtDesc()).thenThrow(new IllegalStateException("db unavailable"));

        toolAuditService.record(
                "mcp_inventory_query",
                "mcp",
                "SUCCESS",
                "ALLOW",
                "matched",
                Map.of("productId", "P011"),
                Map.of("status", "ok"),
                4.5
        );

        List<ToolAuditView> recent = toolAuditService.recent(10);
        assertThat(recent).hasSize(1);
        assertThat(recent.get(0).getToolName()).isEqualTo("mcp_inventory_query");
    }

    @Test
    void shouldIgnoreInvalidPersistedArgumentsJson() {
        ToolAuditRecord record = new ToolAuditRecord();
        record.setAuditId("audit-1");
        record.setTraceId("trace-1");
        record.setToolName("mcp_web_search");
        record.setProvider("mcp");
        record.setStatus("SUCCESS");
        record.setDecision("ALLOW");
        record.setReason("matched");
        record.setArgumentsJson("{broken-json");
        record.setOutputSummary("ok");
        record.setLatencyMs(3.2);
        record.setCreatedAt(Instant.parse("2026-07-01T13:00:00Z"));
        when(repository.findTop100ByOrderByCreatedAtDesc()).thenReturn(List.of(record));

        List<ToolAuditView> recent = toolAuditService.recent(10);

        assertThat(recent).hasSize(1);
        assertThat(recent.get(0).getArguments()).isEmpty();
        assertThat(recent.get(0).getToolName()).isEqualTo("mcp_web_search");
    }
}
