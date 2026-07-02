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
public class MemoryEvaluationCaseRequest {
    private String userId;
    private String feedbackType;
    private String productCategory;
    private Double productPrice;
    private List<String> expectedFacts;
}
