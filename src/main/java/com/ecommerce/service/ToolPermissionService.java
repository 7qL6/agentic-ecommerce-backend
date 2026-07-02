package com.ecommerce.service;

import com.ecommerce.model.ToolAccessContext;
import com.ecommerce.model.ToolPolicyDecision;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ToolPermissionService {

    private final Set<String> allowedTools;
    private final Set<String> deniedTools;
    private final Set<String> adminRoles;
    private final Map<String, Set<String>> rolePolicies;

    public ToolPermissionService(
            @Value("${app.tool-policy.allowed-tools:*}") String allowedTools,
            @Value("${app.tool-policy.denied-tools:}") String deniedTools,
            @Value("${app.tool-policy.admin-roles:admin}") String adminRoles,
            @Value("${app.tool-policy.role-policies:user:mcp_inventory_query|mcp_promotion_query|mcp_web_search;support:mcp_order_lookup|mcp_customer_ticket|mcp_inventory_query|mcp_promotion_query|mcp_web_search;admin:*}") String rolePolicies) {
        this.allowedTools = Arrays.stream(allowedTools.split(","))
                .map(String::trim)
                .filter(item -> !item.isBlank())
                .collect(Collectors.toSet());
        this.deniedTools = splitCsv(deniedTools);
        this.adminRoles = splitCsv(adminRoles).stream().map(String::toLowerCase).collect(Collectors.toSet());
        this.rolePolicies = parseRolePolicies(rolePolicies);
    }

    public void assertAllowed(String toolName) {
        assertAllowed(toolName, ToolAccessContext.builder().build());
    }

    public void assertAllowed(String toolName, ToolAccessContext context) {
        ToolPolicyDecision decision = decide(toolName, context);
        if ("ALLOW".equals(decision.getDecision())) {
            return;
        }
        throw new IllegalArgumentException("Tool is not allowed by policy: " + toolName + " reason=" + decision.getReason());
    }

    public ToolPolicyDecision decide(String toolName, ToolAccessContext context) {
        ToolAccessContext safeContext = context == null ? ToolAccessContext.builder().build() : context;
        String role = normalizeRole(safeContext.getRole());
        if (toolName == null || toolName.isBlank()) {
            return decision(toolName, safeContext, "DENY", "blank_tool");
        }
        if (deniedTools.contains(toolName)) {
            return decision(toolName, safeContext, "DENY", "tool_denied");
        }
        if (!allowedTools.contains("*") && !allowedTools.contains(toolName)) {
            return decision(toolName, safeContext, "DENY", "not_in_global_allowlist");
        }
        if (adminRoles.contains(role)) {
            return decision(toolName, safeContext, "ALLOW", "admin_role");
        }
        Set<String> roleAllowedTools = rolePolicies.getOrDefault(role, Set.of());
        if (!roleAllowedTools.contains("*") && !roleAllowedTools.contains(toolName)) {
            return decision(toolName, safeContext, "DENY", "role_policy_denied");
        }
        if (!hasScope(toolName, safeContext.getScopes())) {
            return decision(toolName, safeContext, "DENY", "missing_scope");
        }
        if (isUserScopedTool(toolName) && !sameSubjectAsArgumentUser(safeContext)) {
            return decision(toolName, safeContext, "DENY", "cross_user_access_denied");
        }
        return decision(toolName, safeContext, "ALLOW", "policy_allowed");
    }

    public Map<String, Object> policySummary() {
        return Map.of(
                "allowedTools", allowedTools,
                "deniedTools", deniedTools,
                "adminRoles", adminRoles,
                "rolePolicies", rolePolicies
        );
    }

    private boolean hasScope(String toolName, List<String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return true;
        }
        return scopes.contains("*")
                || scopes.contains("tool:*")
                || scopes.contains("tool:" + toolName)
                || scopes.contains(requiredScope(toolName));
    }

    private String requiredScope(String toolName) {
        if ("mcp_customer_ticket".equals(toolName)) {
            return "support:write";
        }
        if ("mcp_order_lookup".equals(toolName)) {
            return "order:read";
        }
        return "tool:read";
    }

    private boolean isUserScopedTool(String toolName) {
        return "mcp_order_lookup".equals(toolName) || "mcp_customer_ticket".equals(toolName);
    }

    private boolean sameSubjectAsArgumentUser(ToolAccessContext context) {
        Object argumentUserId = context.getArguments() == null ? null : context.getArguments().get("userId");
        if (argumentUserId == null || context.getSubjectId() == null || context.getSubjectId().isBlank()) {
            return true;
        }
        return context.getSubjectId().equals(argumentUserId.toString());
    }

    private ToolPolicyDecision decision(String toolName, ToolAccessContext context, String decision, String reason) {
        return ToolPolicyDecision.builder()
                .toolName(toolName)
                .subjectId(context.getSubjectId())
                .role(normalizeRole(context.getRole()))
                .tenantId(context.getTenantId())
                .decision(decision)
                .reason(reason)
                .build();
    }

    private String normalizeRole(String role) {
        return role == null || role.isBlank() ? "user" : role.trim().toLowerCase();
    }

    private Set<String> splitCsv(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(item -> !item.isBlank())
                .collect(Collectors.toSet());
    }

    private Map<String, Set<String>> parseRolePolicies(String value) {
        Map<String, Set<String>> policies = new HashMap<>();
        if (value == null || value.isBlank()) {
            return policies;
        }
        for (String rule : value.split(";")) {
            String[] parts = rule.split(":", 2);
            if (parts.length == 2) {
                policies.put(normalizeRole(parts[0]), Arrays.stream(parts[1].split("\\|"))
                        .map(String::trim)
                        .filter(item -> !item.isBlank())
                        .collect(Collectors.toSet()));
            }
        }
        return policies;
    }
}
