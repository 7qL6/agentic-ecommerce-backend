package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserTaskMemoryRequest {
    private String traceId;
    private String goal;
    private String workflow;
    private String status;
    private String outcomeSummary;
    private String nextAction;
    private Double importance;
}
