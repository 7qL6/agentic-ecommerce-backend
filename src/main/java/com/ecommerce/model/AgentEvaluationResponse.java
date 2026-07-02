package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentEvaluationResponse {
    private int sampleCount;
    private double intentAccuracy;
    private double plannerRouteAccuracy;
    private AgentEvaluationMetrics fixedWorkflowMetrics;
    private AgentEvaluationMetrics agenticWorkflowMetrics;
    private List<AgentEvaluationCaseResult> caseResults;
    @Builder.Default
    private Instant generatedAt = Instant.now();
}
