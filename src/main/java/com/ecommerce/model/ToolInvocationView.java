package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolInvocationView {
    private Integer sequence;
    private String toolName;
    private String status;
    private String inputSummary;
    private String outputSummary;
    private Double latencyMs;
    private String errorMessage;
}
