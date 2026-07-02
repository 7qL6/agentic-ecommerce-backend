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
public class AgentEvaluationSample {
    private String id;
    private String userId;
    private String queryText;
    private String expectedIntent;
    private String expectedRoute;
    private String expectedCategory;
    private Double expectedBudgetMax;
    @Builder.Default
    private Integer numItems = 3;
    @Builder.Default
    private boolean evaluateRecommendationChains = false;
    @Builder.Default
    private List<String> expectedTools = List.of();
}
