package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserTaskMemoryView {
    private String taskId;
    private String userId;
    private String traceId;
    private String goal;
    private String workflow;
    private String status;
    private String outcomeSummary;
    private String nextAction;
    private Double importance;
    private Instant createdAt;
    private Instant updatedAt;
}
