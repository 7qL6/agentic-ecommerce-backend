package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentEvaluationMetrics {
    private int totalEvaluated;
    private double successRate;
    private double budgetComplianceRate;
    private double preferenceCategoryHitRate;
    private double jsonParseSuccessRate;
    private double toolInvocationSuccessRate;
    private double averageLatencyMs;
    private double fallbackRatio;
}
