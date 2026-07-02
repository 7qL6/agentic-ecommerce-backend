package com.ecommerce.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@Profile("prod")
public class ProductionConfigValidator {

    private final boolean enforce;
    private final boolean llmMockEnabled;
    private final boolean securityEnabled;
    private final String apiKeys;
    private final boolean rateLimitEnabled;
    private final String vectorStoreProvider;
    private final String embeddingProvider;
    private final boolean embeddingFallbackEnabled;
    private final boolean mcpEnabled;
    private final String mcpGatewayUrl;
    private final boolean mcpStdioEnabled;
    private final String mcpStdioCommand;

    public ProductionConfigValidator(
            @Value("${app.readiness.enforce-prod:true}") boolean enforce,
            @Value("${app.llm.mock-enabled:true}") boolean llmMockEnabled,
            @Value("${app.security.enabled:false}") boolean securityEnabled,
            @Value("${app.security.api-keys:}") String apiKeys,
            @Value("${app.security.rate-limit.enabled:false}") boolean rateLimitEnabled,
            @Value("${app.rag.vector-store.provider:memory}") String vectorStoreProvider,
            @Value("${app.rag.embedding.provider:local}") String embeddingProvider,
            @Value("${app.rag.embedding.fallback-enabled:true}") boolean embeddingFallbackEnabled,
            @Value("${app.mcp.enabled:true}") boolean mcpEnabled,
            @Value("${app.mcp.gateway-url:}") String mcpGatewayUrl,
            @Value("${app.mcp.stdio.enabled:false}") boolean mcpStdioEnabled,
            @Value("${app.mcp.stdio.command:}") String mcpStdioCommand) {
        this.enforce = enforce;
        this.llmMockEnabled = llmMockEnabled;
        this.securityEnabled = securityEnabled;
        this.apiKeys = clean(apiKeys);
        this.rateLimitEnabled = rateLimitEnabled;
        this.vectorStoreProvider = clean(vectorStoreProvider);
        this.embeddingProvider = clean(embeddingProvider);
        this.embeddingFallbackEnabled = embeddingFallbackEnabled;
        this.mcpEnabled = mcpEnabled;
        this.mcpGatewayUrl = clean(mcpGatewayUrl);
        this.mcpStdioEnabled = mcpStdioEnabled;
        this.mcpStdioCommand = clean(mcpStdioCommand);
    }

    @PostConstruct
    public void validate() {
        if (!enforce) {
            return;
        }
        List<String> problems = validationProblems();
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Production configuration is not ready: " + String.join("; ", problems));
        }
    }

    public List<String> validationProblems() {
        List<String> problems = new ArrayList<>();
        if (llmMockEnabled) {
            problems.add("app.llm.mock-enabled must be false");
        }
        if (!securityEnabled) {
            problems.add("app.security.enabled must be true");
        }
        if (apiKeys.isBlank()) {
            problems.add("app.security.api-keys must be configured");
        }
        if (!rateLimitEnabled) {
            problems.add("app.security.rate-limit.enabled must be true");
        }
        if (vectorStoreProvider.isBlank() || "memory".equalsIgnoreCase(vectorStoreProvider)) {
            problems.add("app.rag.vector-store.provider must use a durable provider such as pgvector");
        }
        if (embeddingProvider.isBlank() || "local".equalsIgnoreCase(embeddingProvider)) {
            problems.add("app.rag.embedding.provider must use a real embedding provider");
        }
        if (embeddingFallbackEnabled) {
            problems.add("app.rag.embedding.fallback-enabled must be false");
        }
        if (mcpEnabled && mcpGatewayUrl.isBlank() && (!mcpStdioEnabled || mcpStdioCommand.isBlank())) {
            problems.add("MCP must configure either app.mcp.gateway-url or app.mcp.stdio.command");
        }
        return problems;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}