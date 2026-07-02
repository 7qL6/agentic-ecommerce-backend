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
public class RecommendationHistoryResponse {
    private String requestId;
    private String userId;
    private String scene;
    private int numItems;
    private String experimentGroup;
    private double totalLatencyMs;
    private Instant createdAt;
    private List<RecommendationItemView> items;
    private List<AgentExecutionTraceView> traces;
}
