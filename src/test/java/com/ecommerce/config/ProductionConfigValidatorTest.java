package com.ecommerce.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionConfigValidatorTest {

    @Test
    void shouldRejectUnsafeProductionConfiguration() {
        ProductionConfigValidator validator = new ProductionConfigValidator(
                true,
                true,
                false,
                "",
                false,
                "memory",
                "local",
                true,
                true,
                "",
                false,
                ""
        );

        assertThat(validator.validationProblems())
                .contains(
                        "app.llm.mock-enabled must be false",
                        "app.security.enabled must be true",
                        "app.security.api-keys must be configured",
                        "app.security.rate-limit.enabled must be true",
                        "app.rag.vector-store.provider must use a durable provider such as pgvector",
                        "app.rag.embedding.provider must use a real embedding provider",
                        "app.rag.embedding.fallback-enabled must be false",
                        "MCP must configure either app.mcp.gateway-url or app.mcp.stdio.command"
                );
        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Production configuration is not ready");
    }

    @Test
    void shouldAcceptHardenedProductionConfiguration() {
        ProductionConfigValidator validator = new ProductionConfigValidator(
                true,
                false,
                true,
                "prod-key",
                true,
                "pgvector",
                "openai",
                false,
                true,
                "http://mcp-gateway:8081",
                false,
                ""
        );

        assertThat(validator.validationProblems()).isEmpty();
        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void shouldAllowExplicitlyDisabledEnforcement() {
        ProductionConfigValidator validator = new ProductionConfigValidator(
                false,
                true,
                false,
                "",
                false,
                "memory",
                "local",
                true,
                true,
                "",
                false,
                ""
        );

        assertThat(validator.validationProblems()).isNotEmpty();
        assertThatCode(validator::validate).doesNotThrowAnyException();
    }
}