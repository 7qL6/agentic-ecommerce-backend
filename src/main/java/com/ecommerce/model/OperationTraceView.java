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
public class OperationTraceView {
    private String traceId;
    private String spanId;
    private String parentSpanId;
    private String operationName;
    private String component;
    private String status;
    private Double latencyMs;
    private Map<String, Object> attributes;
    private String errorMessage;
    private Instant createdAt;
}
