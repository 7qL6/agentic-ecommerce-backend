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
public class MemoryEvaluationCaseResult {
    private String userId;
    private List<String> expectedFacts;
    private List<String> actualFacts;
    private Boolean hit;
    private Double recall;
    private Double latencyMs;
}
