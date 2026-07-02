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
public class HarnessEvaluationCaseResult {
    private String workflow;
    private String runId;
    private String traceId;
    private String expectedStatus;
    private String actualStatus;
    private Boolean passed;
    private Double latencyMs;
    private List<String> matchedProductIds;
    private List<String> matchedTools;
    private List<String> failedAssertions;
    private String errorMessage;
}
