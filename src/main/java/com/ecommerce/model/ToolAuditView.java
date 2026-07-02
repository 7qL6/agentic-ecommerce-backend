package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolAuditView {
    private String auditId;
    private String traceId;
    private String toolName;
    private String provider;
    private String status;
    private String decision;
    private String reason;
    private Map<String, Object> arguments;
    private String outputSummary;
    private Double latencyMs;
    private Instant createdAt;
}
