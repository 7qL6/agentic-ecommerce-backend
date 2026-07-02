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
public class MemoryEvaluationResponse {
    private Integer totalCases;
    private Double hitRate;
    private Double averageRecall;
    private Double averageLatencyMs;
    private List<MemoryEvaluationCaseResult> cases;
}
