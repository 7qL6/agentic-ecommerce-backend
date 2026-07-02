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
public class RagQueryResponse {
    private String queryText;
    private String answer;
    private Boolean grounded;
    private List<String> guardrailWarnings;
    private List<KnowledgeChunkView> retrievedChunks;
    private List<RagCitationView> citations;
    private RagRetrievalMetricsView metrics;
}
