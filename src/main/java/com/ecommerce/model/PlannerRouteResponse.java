package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlannerRouteResponse {
    private String userId;
    private String queryText;
    private String route;
    private String plannerIntent;
    private String plannerReason;
    private String strategy;
    private UserMemoryView memorySnapshot;
    private Map<String, Object> routeSignals;
    private AgenticRecommendationResponse recommendation;
    private List<Product> comparedProducts;
    private String comparisonSummary;
    private List<Product> discountProducts;
    private String discountSummary;
    private String knowledgeAnswer;
    private List<KnowledgeChunkView> retrievedKnowledge;
    private List<String> knowledgeReferences;
    private String afterSalesAnswer;
    private List<String> afterSalesSteps;
}
