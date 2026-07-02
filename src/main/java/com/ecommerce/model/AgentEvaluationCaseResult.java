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
public class AgentEvaluationCaseResult {
    private String sampleId;
    private String queryText;
    private String expectedIntent;
    private String recognizedIntent;
    private boolean intentMatched;
    private String expectedRoute;
    private String actualRoute;
    private boolean routeMatched;
    private boolean fixedBudgetOk;
    private boolean fixedCategoryOk;
    private double fixedLatencyMs;
    private boolean agenticJsonParseOk;
    private boolean agenticToolSuccess;
    private boolean agenticBudgetOk;
    private boolean agenticCategoryOk;
    private double agenticLatencyMs;
    private boolean agenticFallbackUsed;
    private String agenticReasoningStyle;
    private List<String> usedTools;
}
