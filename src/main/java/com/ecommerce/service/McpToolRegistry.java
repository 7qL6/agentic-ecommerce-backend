package com.ecommerce.service;

import com.ecommerce.model.AgentToolDescriptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

@Component
public class McpToolRegistry implements AgentToolRegistry {

    private final boolean enabled;
    private final String configuredTools;
    private final McpStdioClient mcpStdioClient;
    private static final List<String> DEFAULT_TOOLS = List.of(
            "mcp_order_lookup",
            "mcp_inventory_query",
            "mcp_promotion_query",
            "mcp_customer_ticket",
            "mcp_web_search"
    );

    public McpToolRegistry(
            @Value("${app.mcp.enabled:false}") boolean enabled,
            @Value("${app.mcp.tools:}") String configuredTools,
            McpStdioClient mcpStdioClient) {
        this.enabled = enabled;
        this.configuredTools = configuredTools;
        this.mcpStdioClient = mcpStdioClient;
    }

    @Override
    public List<AgentToolDescriptor> listTools() {
        if (enabled && mcpStdioClient.available()) {
            List<AgentToolDescriptor> stdioTools = mcpStdioClient.listTools();
            if (!stdioTools.isEmpty()) {
                return stdioTools;
            }
        }
        if (!enabled || configuredTools == null || configuredTools.isBlank()) {
            return enabled ? DEFAULT_TOOLS.stream().map(this::descriptor).toList() : List.of();
        }
        return Arrays.stream(configuredTools.split(","))
                .map(String::trim)
                .filter(name -> !name.isBlank())
                .map(this::descriptor)
                .toList();
    }

    private AgentToolDescriptor descriptor(String name) {
        return AgentToolDescriptor.builder()
                .name(name)
                .description(description(name))
                .provider("mcp")
                .transport("mcp")
                .enabled(true)
                .inputHints(inputHints(name))
                .build();
    }

    private String description(String name) {
        return switch (name) {
            case "mcp_order_lookup" -> "Look up order status and purchased items.";
            case "mcp_inventory_query" -> "Query real-time product inventory.";
            case "mcp_promotion_query" -> "Query active promotions and coupons.";
            case "mcp_customer_ticket" -> "Prepare a customer support ticket.";
            case "mcp_web_search" -> "Search external web information.";
            default -> "External MCP tool registered through app.mcp.tools.";
        };
    }

    private List<String> inputHints(String name) {
        return switch (name) {
            case "mcp_order_lookup" -> List.of("userId", "orderId");
            case "mcp_inventory_query" -> List.of("productId");
            case "mcp_promotion_query" -> List.of("userId", "category", "productId");
            case "mcp_customer_ticket" -> List.of("userId", "issueType", "summary");
            case "mcp_web_search" -> List.of("query");
            default -> List.of();
        };
    }
}
