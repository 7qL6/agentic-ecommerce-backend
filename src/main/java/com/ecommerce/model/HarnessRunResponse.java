package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class HarnessRunResponse {
    private String runId;
    private String parentRunId;
    private String traceId;
    private String workflow;
    private String userId;
    private String queryText;
    private String status;
    private Double latencyMs;
    private HarnessRunRequest request;
    private Map<String, Object> responsePayload;
    private List<HarnessStepView> trajectory;
    private List<ToolInvocationView> toolTraces;
    private String errorMessage;
    @Builder.Default
    private Instant createdAt = Instant.now();
}
