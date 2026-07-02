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
public class RagEvaluationCaseResult {
    private String queryText;
    private List<String> expectedChunkIds;
    private List<String> expectedProductIds;
    private List<String> retrievedChunkIds;
    private List<String> retrievedProductIds;
    private Boolean hit;
    private Double recallAtK;
    private Double latencyMs;
}
