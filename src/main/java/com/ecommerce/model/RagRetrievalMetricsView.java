package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RagRetrievalMetricsView {
    private String retrievalMode;
    private Integer candidateCount;
    private Integer returnedCount;
    private Double maxScore;
    private Boolean rerankingEnabled;
}
