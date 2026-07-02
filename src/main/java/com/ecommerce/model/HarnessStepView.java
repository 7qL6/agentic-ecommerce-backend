package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HarnessStepView {
    private Integer sequence;
    private String stepName;
    private String status;
    private Double latencyMs;
    private String summary;
    private String errorMessage;
}
