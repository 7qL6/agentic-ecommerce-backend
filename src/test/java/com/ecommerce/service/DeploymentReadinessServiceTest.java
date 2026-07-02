package com.ecommerce.service;

import com.ecommerce.common.ApiKeySecurityFilter;
import com.ecommerce.common.RateLimitService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeploymentReadinessServiceTest {

    @Test
    void shouldReportWarningsForDemoConfiguration() {
        ApiKeySecurityFilter apiKeySecurityFilter = mock(ApiKeySecurityFilter.class);
        RateLimitService rateLimitService = mock(RateLimitService.class);
        when(apiKeySecurityFilter.enabled()).thenReturn(false);
        when(rateLimitService.enabled()).thenReturn(false);

        DeploymentReadinessService service = new DeploymentReadinessService(
                apiKeySecurityFilter,
                rateLimitService,
                Optional.empty(),
                true,
                true,
                "",
                false,
                "",
                "memory",
                "local",
                true,
                true,
                ""
        );

        Map<String, Object> report = service.report();

        assertThat(report.get("status")).isEqualTo("WARN");
        assertThat(report.get("totalChecks")).isEqualTo(8);
        assertThat((String) report.get("recommendation")).contains("production hardening");
        assertThat(checks(report))
                .anySatisfy(check -> {
                    assertThat(check.get("name")).isEqualTo("llm");
                    assertThat(check.get("status")).isEqualTo("WARN");
                })
                .anySatisfy(check -> {
                    assertThat(check.get("name")).isEqualTo("mcp");
                    assertThat(check.get("message")).isEqualTo("MCP falls back to built-in demo tools.");
                })
                .anySatisfy(check -> {
                    assertThat(check.get("name")).isEqualTo("flyway");
                    assertThat(check.get("status")).isEqualTo("WARN");
                });
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> checks(Map<String, Object> report) {
        return (List<Map<String, Object>>) report.get("checks");
    }
}
