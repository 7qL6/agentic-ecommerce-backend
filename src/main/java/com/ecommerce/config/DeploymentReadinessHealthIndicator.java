package com.ecommerce.config;

import com.ecommerce.service.DeploymentReadinessService;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component("deploymentReadiness")
public class DeploymentReadinessHealthIndicator implements HealthIndicator {

    private final DeploymentReadinessService deploymentReadinessService;

    public DeploymentReadinessHealthIndicator(DeploymentReadinessService deploymentReadinessService) {
        this.deploymentReadinessService = deploymentReadinessService;
    }

    @Override
    public Health health() {
        Map<String, Object> report = deploymentReadinessService.report();
        String status = String.valueOf(report.getOrDefault("status", "WARN"));
        Health.Builder builder = "BLOCKED".equalsIgnoreCase(status) ? Health.down() : Health.up();
        return builder
                .withDetail("readinessStatus", status)
                .withDetail("readyChecks", report.get("readyChecks"))
                .withDetail("totalChecks", report.get("totalChecks"))
                .withDetail("recommendation", report.get("recommendation"))
                .build();
    }
}