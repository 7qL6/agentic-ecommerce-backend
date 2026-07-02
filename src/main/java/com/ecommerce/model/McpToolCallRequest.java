package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpToolCallRequest {
    private String subjectId;
    private String role;
    private String tenantId;
    @Builder.Default
    private java.util.List<String> scopes = java.util.List.of();
    @Builder.Default
    private Map<String, Object> arguments = Map.of();
}
