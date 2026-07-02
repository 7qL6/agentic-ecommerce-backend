package com.ecommerce.config;

import com.ecommerce.service.DeploymentReadinessService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeploymentReadinessHealthIndicatorTest {

    private final DeploymentReadinessService readinessService = mock(DeploymentReadinessService.class);
    private final DeploymentReadinessHealthIndicator healthIndicator = new DeploymentReadinessHealthIndicator(readinessService);

    @Test
    void shouldStayUpWhenReadinessHasWarnings() {
        when(readinessService.report()).thenReturn(Map.of(
                "status", "WARN",
                "readyChecks", 5,
                "totalChecks", 8,
                "recommendation", "Project can run, but some production hardening switches are still relaxed."
        ));

        Health health = healthIndicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("readinessStatus", "WARN");
        assertThat(health.getDetails()).containsEntry("readyChecks", 5);
    }

    @Test
    void shouldGoDownWhenReadinessIsBlocked() {
        when(readinessService.report()).thenReturn(Map.of(
                "status", "BLOCKED",
                "readyChecks", 3,
                "totalChecks", 8,
                "recommendation", "Fix blocked checks before deploying."
        ));

        Health health = healthIndicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("readinessStatus", "BLOCKED");
    }
}