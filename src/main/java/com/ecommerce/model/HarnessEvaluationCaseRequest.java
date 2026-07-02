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
public class HarnessEvaluationCaseRequest {
    private String workflow;
    private String userId;
    private String queryText;
    private String expectedStatus;
    private List<String> expectedProductIds;
    private List<String> expectedTools;
    private Integer minToolCalls;
    private Double maxLatencyMs;
}
