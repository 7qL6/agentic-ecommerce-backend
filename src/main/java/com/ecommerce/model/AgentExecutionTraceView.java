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
public class AgentExecutionTraceView {
    private String requestId;
    private String agentName;
    private String stage;
    private String status;
    private double latencyMs;
    private String errorMessage;
    private boolean fallbackUsed;
    private Instant createdAt;
}
