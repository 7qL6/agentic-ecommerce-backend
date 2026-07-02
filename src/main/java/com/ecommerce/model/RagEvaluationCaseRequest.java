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
public class RagEvaluationCaseRequest {
    private String queryText;
    private List<String> expectedChunkIds;
    private List<String> expectedProductIds;
    @Builder.Default
    private Integer topK = 3;
}
