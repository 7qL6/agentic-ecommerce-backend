package com.ecommerce.service;

import com.ecommerce.common.ApiKeySecurityFilter;
import com.ecommerce.common.RateLimitService;
import com.ecommerce.model.ToolAuditView;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Service
public class ObservabilityService {

    private final MeterRegistry meterRegistry;
    private final ToolAuditService toolAuditService;
    private final ToolPermissionService toolPermissionService;
    private final ApiKeySecurityFilter apiKeySecurityFilter;
    private final RateLimitService rateLimitService;
    private final Optional<BuildProperties> buildProperties;

    public ObservabilityService(
            MeterRegistry meterRegistry,
            ToolAuditService toolAuditService,
            ToolPermissionService toolPermissionService,
            ApiKeySecurityFilter apiKeySecurityFilter,
            RateLimitService rateLimitService,
            Optional<BuildProperties> buildProperties) {
        this.meterRegistry = meterRegistry;
        this.toolAuditService = toolAuditService;
        this.toolPermissionService = toolPermissionService;
        this.apiKeySecurityFilter = apiKeySecurityFilter;
        this.rateLimitService = rateLimitService;
        this.buildProperties = buildProperties;
    }

    public void recordToolCall(String toolName, String status, String decision, double latencyMs) {
        Counter.builder("ecommerce.tool.calls")
                .tag("tool", safe(toolName))
                .tag("status", safe(status))
                .tag("decision", safe(decision))
                .register(meterRegistry)
                .increment();
        Timer.builder("ecommerce.tool.latency")
                .tag("tool", safe(toolName))
                .tag("status", safe(status))
                .register(meterRegistry)
                .record((long) (latencyMs * 1_000_000), TimeUnit.NANOSECONDS);
    }

    public void recordHarnessRun(String workflow, String status, double latencyMs) {
        Counter.builder("ecommerce.harness.runs")
                .tag("workflow", safe(workflow))
                .tag("status", safe(status))
                .register(meterRegistry)
                .increment();
        Timer.builder("ecommerce.harness.latency")
                .tag("workflow", safe(workflow))
                .tag("status", safe(status))
                .register(meterRegistry)
                .record((long) (latencyMs * 1_000_000), TimeUnit.NANOSECONDS);
    }

    public void recordEvaluation(String type, double score, double latencyMs) {
        meterRegistry.gauge("ecommerce.evaluation.score", List.of(io.micrometer.core.instrument.Tag.of("type", safe(type))), score);
        Timer.builder("ecommerce.evaluation.latency")
                .tag("type", safe(type))
                .register(meterRegistry)
                .record((long) (latencyMs * 1_000_000), TimeUnit.NANOSECONDS);
    }

    public Map<String, Object> summary() {
        return Map.of(
                "service", "multi-agent-ecommerce",
                "version", buildProperties.map(BuildProperties::getVersion).orElse("dev"),
                "security", Map.of(
                        "enabled", apiKeySecurityFilter.enabled(),
                        "adminRoles", apiKeySecurityFilter.adminRoles(),
                        "adminPrefixes", apiKeySecurityFilter.adminPrefixes(),
                        "rateLimit", rateLimitService.summary()
                ),
                "toolPolicy", toolPermissionService.policySummary(),
                "recentToolAudits", toolAuditService.recent(10).stream().map(this::auditSummary).toList(),
                "metrics", Map.of(
                        "actuator", "/actuator/metrics",
                        "prometheus", "/actuator/prometheus",
                        "health", "/actuator/health"
                ),
                "readiness", "/api/v1/observability/readiness",
                "traces", Map.of(
                        "recent", "/api/v1/operation-traces",
                        "byTraceId", "/api/v1/operation-traces/{traceId}"
                )
        );
    }

    private Map<String, Object> auditSummary(ToolAuditView audit) {
        return Map.of(
                "auditId", audit.getAuditId(),
                "traceId", audit.getTraceId() == null ? "" : audit.getTraceId(),
                "toolName", audit.getToolName(),
                "status", audit.getStatus(),
                "decision", audit.getDecision(),
                "reason", audit.getReason() == null ? "" : audit.getReason()
        );
    }

    private String safe(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }
}
