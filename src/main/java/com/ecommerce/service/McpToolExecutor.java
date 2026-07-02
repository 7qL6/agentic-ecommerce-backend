package com.ecommerce.service;

import com.ecommerce.model.ToolAccessContext;
import com.ecommerce.model.ToolPolicyDecision;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class McpToolExecutor {

    private final boolean enabled;
    private final String gatewayUrl;
    private final RestClient restClient;
    private final ToolPermissionService toolPermissionService;
    private final ToolAuditService toolAuditService;
    private final McpStdioClient mcpStdioClient;
    private final ObservabilityService observabilityService;
    private final ToolOutputSanitizer toolOutputSanitizer;
    private final OperationTraceService operationTraceService;

    public McpToolExecutor(
            @Value("${app.mcp.enabled:true}") boolean enabled,
            @Value("${app.mcp.gateway-url:}") String gatewayUrl,
            ToolPermissionService toolPermissionService,
            ToolAuditService toolAuditService,
            McpStdioClient mcpStdioClient,
            ObservabilityService observabilityService,
            ToolOutputSanitizer toolOutputSanitizer,
            OperationTraceService operationTraceService) {
        this.enabled = enabled;
        this.gatewayUrl = gatewayUrl == null ? "" : gatewayUrl.trim();
        this.restClient = RestClient.create();
        this.toolPermissionService = toolPermissionService;
        this.toolAuditService = toolAuditService;
        this.mcpStdioClient = mcpStdioClient;
        this.observabilityService = observabilityService;
        this.toolOutputSanitizer = toolOutputSanitizer;
        this.operationTraceService = operationTraceService;
    }

    public Map<String, Object> execute(String toolName, Map<String, Object> arguments) {
        return execute(toolName, arguments, ToolAccessContext.builder().arguments(arguments).build());
    }

    public Map<String, Object> execute(String toolName, Map<String, Object> arguments, ToolAccessContext context) {
        return operationTraceService.trace("mcp.tool.execute", "mcp", Map.of(
                "toolName", toolName == null ? "" : toolName
        ), () -> executeInternal(toolName, arguments, context));
    }

    private Map<String, Object> executeInternal(String toolName, Map<String, Object> arguments, ToolAccessContext context) {
        long start = System.nanoTime();
        if (!enabled) {
            Map<String, Object> output = Map.of(
                    "tool", toolName,
                    "status", "disabled",
                    "message", "MCP tool execution is disabled by app.mcp.enabled=false"
            );
            toolAuditService.record(toolName, "mcp", "SKIPPED", "DENY", "mcp_disabled", arguments, output, elapsedMs(start));
            observabilityService.recordToolCall(toolName, "SKIPPED", "DENY", elapsedMs(start));
            return output;
        }
        try {
            ToolAccessContext resolvedContext = context == null
                    ? ToolAccessContext.builder().arguments(arguments).build()
                    : context;
            resolvedContext.setArguments(arguments);
            ToolPolicyDecision decision = toolPermissionService.decide(toolName, resolvedContext);
            toolPermissionService.assertAllowed(toolName, resolvedContext);
            Map<String, Object> output = toolOutputSanitizer.sanitize(executeConfigured(toolName, arguments));
            toolAuditService.record(toolName, "mcp", "SUCCESS", decision.getDecision(), decision.getReason() + ":" + executionReason(), arguments, output, elapsedMs(start));
            observabilityService.recordToolCall(toolName, "SUCCESS", decision.getDecision(), elapsedMs(start));
            return output;
        } catch (RuntimeException exception) {
            toolAuditService.record(toolName, "mcp", "ERROR", "DENY", exception.getMessage(), arguments, null, elapsedMs(start));
            observabilityService.recordToolCall(toolName, "ERROR", "DENY", elapsedMs(start));
            throw exception;
        }
    }

    private Map<String, Object> executeConfigured(String toolName, Map<String, Object> arguments) {
        if (mcpStdioClient.available()) {
            return mcpStdioClient.callTool(toolName, arguments);
        }
        if (!gatewayUrl.isBlank()) {
            return executeRemote(toolName, arguments);
        }
        return executeDemo(toolName, arguments);
    }

    private String executionReason() {
        if (mcpStdioClient.available()) {
            return "stdio_client";
        }
        return gatewayUrl.isBlank() ? "demo_gateway" : "remote_gateway";
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> executeRemote(String toolName, Map<String, Object> arguments) {
        Object response = restClient.post()
                .uri(gatewayUrl + "/tools/{toolName}/call", toolName)
                .body(Map.of("arguments", arguments))
                .retrieve()
                .body(Map.class);
        if (response instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of("tool", toolName, "status", "ok", "result", response);
    }

    private Map<String, Object> executeDemo(String toolName, Map<String, Object> arguments) {
        return switch (toolName) {
            case "mcp_order_lookup" -> demoOrderLookup(arguments);
            case "mcp_inventory_query" -> demoInventoryQuery(arguments);
            case "mcp_promotion_query" -> demoPromotionQuery(arguments);
            case "mcp_customer_ticket" -> demoCustomerTicket(arguments);
            case "mcp_web_search" -> demoWebSearch(arguments);
            default -> Map.of(
                    "tool", toolName,
                    "status", "unknown_tool",
                    "arguments", arguments
            );
        };
    }

    private Map<String, Object> demoOrderLookup(Map<String, Object> arguments) {
        String userId = value(arguments, "userId", "unknown-user");
        String orderId = value(arguments, "orderId", "DEMO-ORDER-001");
        return Map.of(
                "tool", "mcp_order_lookup",
                "status", "ok",
                "userId", userId,
                "orderId", orderId,
                "orderStatus", "SHIPPED",
                "items", List.of("P011"),
                "paidAmount", 3499,
                "updatedAt", Instant.now().toString()
        );
    }

    private Map<String, Object> demoInventoryQuery(Map<String, Object> arguments) {
        String productId = value(arguments, "productId", "P011");
        return Map.of(
                "tool", "mcp_inventory_query",
                "status", "ok",
                "productId", productId,
                "availableStock", "P011".equals(productId) ? 280 : 120,
                "warehouse", "CN-EAST-01",
                "fulfillmentEtaHours", 24
        );
    }

    private Map<String, Object> demoPromotionQuery(Map<String, Object> arguments) {
        String category = value(arguments, "category", "tablet");
        return Map.of(
                "tool", "mcp_promotion_query",
                "status", "ok",
                "category", category,
                "campaigns", List.of(
                        Map.of("campaignId", "PROMO-TABLET-100", "title", "Tablet coupon", "discountAmount", 100),
                        Map.of("campaignId", "PROMO-STUDENT", "title", "Student accessory bundle", "discountAmount", 80)
                )
        );
    }

    private Map<String, Object> demoCustomerTicket(Map<String, Object> arguments) {
        String userId = value(arguments, "userId", "unknown-user");
        String issueType = value(arguments, "issueType", "general");
        return Map.of(
                "tool", "mcp_customer_ticket",
                "status", "ok",
                "ticketId", "TICKET-DEMO-" + Math.abs((userId + issueType).hashCode()),
                "userId", userId,
                "issueType", issueType,
                "nextStep", "A support agent should verify order information and contact the user."
        );
    }

    private Map<String, Object> demoWebSearch(Map<String, Object> arguments) {
        String query = value(arguments, "query", "");
        return Map.of(
                "tool", "mcp_web_search",
                "status", "ok",
                "query", query,
                "results", List.of(
                        Map.of("title", "Demo search result", "snippet", "External web search is in demo mode. Configure app.mcp.gateway-url to call a real MCP gateway.")
                )
        );
    }

    private String value(Map<String, Object> arguments, String key, String fallback) {
        Object value = arguments == null ? null : arguments.get(key);
        return value == null ? fallback : value.toString();
    }

    private double elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000.0;
    }
}
