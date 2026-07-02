package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HarnessEvaluationResponse {
    private Integer totalCases;
    private Double passRate;
    private Double averageLatencyMs;
    private Integer failedCases;
    private List<HarnessEvaluationCaseResult> cases;
}
