package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolPolicyDecision {
    private String toolName;
    private String subjectId;
    private String role;
    private String tenantId;
    private String decision;
    private String reason;
}
