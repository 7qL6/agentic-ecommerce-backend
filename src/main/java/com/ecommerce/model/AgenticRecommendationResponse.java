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
public class AgenticRecommendationResponse {
    private String userId;
    private String queryText;
    private String intent;
    private String userNeedSummary;
    private String reasoningStyle;
    private UserMemoryView memorySnapshot;
    private List<String> usedTools;
    private List<ToolInvocationView> toolTraces;
    private List<AgenticRecommendationItem> recommendations;
}
