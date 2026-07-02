package com.ecommerce.service;

import com.ecommerce.common.ApiKeySecurityFilter;
import com.ecommerce.common.RateLimitService;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class DeploymentReadinessService {

    private final ApiKeySecurityFilter apiKeySecurityFilter;
    private final RateLimitService rateLimitService;
    private final Optional<Flyway> flyway;
    private final boolean llmMockEnabled;
    private final boolean mcpEnabled;
    private final String mcpGatewayUrl;
    private final boolean mcpStdioEnabled;
    private final String mcpStdioCommand;
    private final String ragVectorStoreProvider;
    private final String ragEmbeddingProvider;
    private final boolean ragEmbeddingFallbackEnabled;
    private final boolean crossEncoderEnabled;
    private final String crossEncoderEndpointUrl;

    public DeploymentReadinessService(
            ApiKeySecurityFilter apiKeySecurityFilter,
            RateLimitService rateLimitService,
            Optional<Flyway> flyway,
            @Value("${app.llm.mock-enabled:true}") boolean llmMockEnabled,
            @Value("${app.mcp.enabled:true}") boolean mcpEnabled,
            @Value("${app.mcp.gateway-url:}") String mcpGatewayUrl,
            @Value("${app.mcp.stdio.enabled:false}") boolean mcpStdioEnabled,
            @Value("${app.mcp.stdio.command:}") String mcpStdioCommand,
            @Value("${app.rag.vector-store.provider:memory}") String ragVectorStoreProvider,
            @Value("${app.rag.embedding.provider:local}") String ragEmbeddingProvider,
            @Value("${app.rag.embedding.fallback-enabled:true}") boolean ragEmbeddingFallbackEnabled,
            @Value("${app.rag.cross-encoder.enabled:true}") boolean crossEncoderEnabled,
            @Value("${app.rag.cross-encoder.endpoint-url:}") String crossEncoderEndpointUrl) {
        this.apiKeySecurityFilter = apiKeySecurityFilter;
        this.rateLimitService = rateLimitService;
        this.flyway = flyway;
        this.llmMockEnabled = llmMockEnabled;
        this.mcpEnabled = mcpEnabled;
        this.mcpGatewayUrl = clean(mcpGatewayUrl);
        this.mcpStdioEnabled = mcpStdioEnabled;
        this.mcpStdioCommand = clean(mcpStdioCommand);
        this.ragVectorStoreProvider = clean(ragVectorStoreProvider);
        this.ragEmbeddingProvider = clean(ragEmbeddingProvider);
        this.ragEmbeddingFallbackEnabled = ragEmbeddingFallbackEnabled;
        this.crossEncoderEnabled = crossEncoderEnabled;
        this.crossEncoderEndpointUrl = clean(crossEncoderEndpointUrl);
    }

    public Map<String, Object> report() {
        List<Map<String, Object>> checks = new ArrayList<>();
        checks.add(check("llm", llmMockEnabled ? "WARN" : "READY", llmMockEnabled
                ? "LLM is running in mock mode."
                : "LLM mock mode is disabled."));
        checks.add(check("security", apiKeySecurityFilter.enabled() ? "READY" : "WARN", apiKeySecurityFilter.enabled()
                ? "API key security is enabled."
                : "API key security is disabled."));
        checks.add(check("rateLimit", rateLimitService.enabled() ? "READY" : "WARN", rateLimitService.enabled()
                ? "Rate limiting is enabled."
                : "Rate limiting is disabled."));
        checks.add(check("ragVectorStore", "pgvector".equalsIgnoreCase(ragVectorStoreProvider) ? "READY" : "WARN",
                "Active vector store provider is " + fallback(ragVectorStoreProvider, "memory") + "."));
        checks.add(check("ragEmbedding", "openai".equalsIgnoreCase(ragEmbeddingProvider) && !ragEmbeddingFallbackEnabled ? "READY" : "WARN",
                "Embedding provider is " + fallback(ragEmbeddingProvider, "local") + ", fallbackEnabled=" + ragEmbeddingFallbackEnabled + "."));
        checks.add(check("reranking", crossEncoderEnabled && !crossEncoderEndpointUrl.isBlank() ? "READY" : "WARN",
                crossEncoderEnabled
                        ? "Cross-encoder is enabled, endpointConfigured=" + !crossEncoderEndpointUrl.isBlank() + "."
                        : "Cross-encoder reranking is disabled."));
        checks.add(check("mcp", mcpStatus(), mcpMessage()));
        checks.add(check("flyway", flywayStatus(), flywayMessage()));

        long ready = checks.stream().filter(check -> "READY".equals(check.get("status"))).count();
        boolean blocked = checks.stream().anyMatch(check -> "BLOCKED".equals(check.get("status")));
        return Map.of(
                "status", blocked ? "BLOCKED" : ready == checks.size() ? "READY" : "WARN",
                "readyChecks", ready,
                "totalChecks", checks.size(),
                "checks", checks,
                "recommendation", blocked
                        ? "Fix blocked checks before deploying."
                        : ready == checks.size()
                        ? "Production readiness checks look good."
                        : "Project can run, but some production hardening switches are still relaxed."
        );
    }

    private String mcpStatus() {
        if (!mcpEnabled) {
            return "WARN";
        }
        if (mcpStdioEnabled && !mcpStdioCommand.isBlank()) {
            return "READY";
        }
        if (!mcpGatewayUrl.isBlank()) {
            return "READY";
        }
        return "WARN";
    }

    private String mcpMessage() {
        if (!mcpEnabled) {
            return "MCP execution is disabled.";
        }
        if (mcpStdioEnabled && !mcpStdioCommand.isBlank()) {
            return "MCP stdio client is configured.";
        }
        if (!mcpGatewayUrl.isBlank()) {
            return "Remote MCP gateway is configured.";
        }
        return "MCP falls back to built-in demo tools.";
    }

    private String flywayStatus() {
        return flyway.map(value -> value.info().current()).isPresent() ? "READY" : "WARN";
    }

    private String flywayMessage() {
        return flyway.map(value -> {
            MigrationInfo current = value.info().current();
            if (current == null) {
                return "Flyway is available but no migration has been applied.";
            }
            return "Flyway current migration is " + current.getVersion() + " - " + current.getDescription() + ".";
        }).orElse("Flyway bean is not available.");
    }

    private Map<String, Object> check(String name, String status, String message) {
        return Map.of(
                "name", name,
                "status", status,
                "message", message
        );
    }

    private String fallback(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
