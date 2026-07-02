package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolAccessContext {
    private String subjectId;
    private String role;
    private String tenantId;
    private List<String> scopes;
    private Map<String, Object> arguments;
}
