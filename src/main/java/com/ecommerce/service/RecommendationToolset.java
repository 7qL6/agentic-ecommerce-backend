package com.ecommerce.service;

import com.ecommerce.model.Product;
import com.ecommerce.model.AgentToolDescriptor;
import com.ecommerce.model.UserFeedbackRequest;
import com.ecommerce.model.UserFeedbackResponse;
import com.ecommerce.model.UserMemoryView;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Component
public class RecommendationToolset {

    private static final int MAX_KNOWLEDGE_CALLS_PER_REQUEST = 2;

    private final ProductCatalogService productCatalogService;
    private final UserMemoryService userMemoryService;
    private final ProductKnowledgeService productKnowledgeService;
    private final UserFeedbackService userFeedbackService;
    private final ToolInvocationTracker toolInvocationTracker;
    private final CompositeAgentToolRegistry compositeAgentToolRegistry;
    private final McpToolExecutor mcpToolExecutor;
    private final ThreadLocal<Map<String, Object>> responseCache = ThreadLocal.withInitial(HashMap::new);
    private final ThreadLocal<Map<String, Integer>> counters = ThreadLocal.withInitial(HashMap::new);

    public RecommendationToolset(
            ProductCatalogService productCatalogService,
            UserMemoryService userMemoryService,
            ProductKnowledgeService productKnowledgeService,
            UserFeedbackService userFeedbackService,
            ToolInvocationTracker toolInvocationTracker,
            CompositeAgentToolRegistry compositeAgentToolRegistry,
            McpToolExecutor mcpToolExecutor) {
        this.productCatalogService = productCatalogService;
        this.userMemoryService = userMemoryService;
        this.productKnowledgeService = productKnowledgeService;
        this.userFeedbackService = userFeedbackService;
        this.toolInvocationTracker = toolInvocationTracker;
        this.compositeAgentToolRegistry = compositeAgentToolRegistry;
        this.mcpToolExecutor = mcpToolExecutor;
    }

    public void resetSession() {
        responseCache.set(new HashMap<>());
        counters.set(new HashMap<>());
    }

    @Tool(name = "get_user_memory", description = "Load persisted lightweight user preference memory for a user before product recommendation.")
    public UserMemoryView getUserMemory(String userId) {
        return traceTool("get_user_memory", "userId=" + userId,
                () -> userMemoryService.getByUserId(userId));
    }

    @Tool(name = "list_available_tools", description = "List the local and configured MCP tools available to the recommendation agent.")
    public List<AgentToolDescriptor> listAvailableTools() {
        return traceTool("list_available_tools", "all", compositeAgentToolRegistry::listTools);
    }

    @Tool(name = "retrieve_relevant_memory", description = "Retrieve task-relevant user memory facts and recent events for personalization.")
    public List<String> retrieveRelevantMemory(String userId, String query) {
        return traceTool("retrieve_relevant_memory", "userId=%s, query=%s".formatted(userId, query),
                () -> userMemoryService.retrieveRelevantMemory(userId, query));
    }

    @Tool(name = "search_products", description = "Search the product catalog by optional category, price range, preferred brand, and limit.")
    public List<Product> searchProducts(String category, Double priceMin, Double priceMax, String preferredBrand, Integer limit) {
        String inputSummary = "category=%s, priceMin=%s, priceMax=%s, preferredBrand=%s, limit=%s"
                .formatted(category, priceMin, priceMax, preferredBrand, limit);
        return traceTool("search_products", inputSummary,
                () -> productCatalogService.search(category, priceMin, priceMax, preferredBrand, limit));
    }

    @Tool(name = "search_product_knowledge", description = "Search product knowledge snippets useful for recommendation reasoning and product suitability explanation.")
    public List<String> searchProductKnowledge(String query) {
        return retrieveKnowledgeContext(query, 3);
    }

    @Tool(name = "retrieve_knowledge_context", description = "Run RAG retrieval over chunked product specs, review summaries, buying guides, and FAQ knowledge before generating an answer.")
    public List<String> retrieveKnowledgeContext(String query, Integer topK) {
        if (incrementCounter("search_product_knowledge") > MAX_KNOWLEDGE_CALLS_PER_REQUEST) {
            return traceTool("retrieve_knowledge_context", "query=" + query + ", topK=" + topK + " [limit_reached]", List.of());
        }
        int resolvedTopK = topK == null ? 3 : topK;
        return traceTool("retrieve_knowledge_context", "query=" + query + ", topK=" + resolvedTopK,
                () -> productKnowledgeService.search(query).stream().limit(resolvedTopK).toList());
    }

    @Tool(name = "compare_products", description = "Compare a list of products and summarize key tradeoffs across portability, price, and scenario fit.")
    public String compareProducts(List<String> productIds) {
        return traceTool("compare_products", "productIds=" + productIds, () -> {
            List<Product> products = productCatalogService.getByIds(productIds);
            if (products.isEmpty()) {
                return "No products were found for comparison.";
            }
            return products.stream()
                    .map(product -> product.getProductId() + ": " + product.getName()
                            + ", category=" + product.getCategory()
                            + ", price=" + product.getPrice()
                            + ", tags=" + product.getTags())
                    .reduce((left, right) -> left + "\n" + right)
                    .orElse("");
        });
    }

    @Tool(name = "save_user_feedback", description = "Persist click, like, or dislike feedback for a recommended product and update user memory.")
    public UserFeedbackResponse saveUserFeedback(String userId, String requestId, String productId, String feedbackType) {
        String inputSummary = "userId=%s, requestId=%s, productId=%s, feedbackType=%s"
                .formatted(userId, requestId, productId, feedbackType);
        return traceTool("save_user_feedback", inputSummary, () -> userFeedbackService.submit(UserFeedbackRequest.builder()
                .userId(userId)
                .requestId(requestId)
                .productId(productId)
                .feedbackType(feedbackType)
                .build()));
    }

    @Tool(name = "mcp_order_lookup", description = "MCP tool: look up an order by userId and orderId for after-sales or delivery questions.")
    public Map<String, Object> mcpOrderLookup(String userId, String orderId) {
        return traceTool("mcp_order_lookup", "userId=%s, orderId=%s".formatted(userId, orderId),
                () -> mcpToolExecutor.execute("mcp_order_lookup", arguments(
                        "userId", userId,
                        "orderId", orderId)));
    }

    @Tool(name = "mcp_inventory_query", description = "MCP tool: query real-time inventory for a productId before final recommendation.")
    public Map<String, Object> mcpInventoryQuery(String productId) {
        return traceTool("mcp_inventory_query", "productId=" + productId,
                () -> mcpToolExecutor.execute("mcp_inventory_query", arguments("productId", productId)));
    }

    @Tool(name = "mcp_promotion_query", description = "MCP tool: query active campaigns or coupons by category, productId, and userId.")
    public Map<String, Object> mcpPromotionQuery(String userId, String category, String productId) {
        return traceTool("mcp_promotion_query", "userId=%s, category=%s, productId=%s".formatted(userId, category, productId),
                () -> mcpToolExecutor.execute("mcp_promotion_query", arguments(
                        "userId", userId,
                        "category", category,
                        "productId", productId)));
    }

    @Tool(name = "mcp_customer_ticket", description = "MCP tool: create or prepare a customer support ticket for after-sales workflows.")
    public Map<String, Object> mcpCustomerTicket(String userId, String issueType, String summary) {
        return traceTool("mcp_customer_ticket", "userId=%s, issueType=%s".formatted(userId, issueType),
                () -> mcpToolExecutor.execute("mcp_customer_ticket", arguments(
                        "userId", userId,
                        "issueType", issueType,
                        "summary", summary)));
    }

    @Tool(name = "mcp_web_search", description = "MCP tool: run external web search for fresh product or policy information when local knowledge is insufficient.")
    public Map<String, Object> mcpWebSearch(String query) {
        return traceTool("mcp_web_search", "query=" + query,
                () -> mcpToolExecutor.execute("mcp_web_search", arguments("query", query)));
    }

    private Map<String, Object> arguments(Object... keysAndValues) {
        Map<String, Object> arguments = new HashMap<>();
        for (int index = 0; index + 1 < keysAndValues.length; index += 2) {
            arguments.put(String.valueOf(keysAndValues[index]), keysAndValues[index + 1]);
        }
        return arguments;
    }

    private <T> T traceTool(String toolName, String inputSummary, T precomputedResult) {
        toolInvocationTracker.recordSuccess(toolName, inputSummary, precomputedResult, 0.0);
        return precomputedResult;
    }

    private <T> T traceTool(String toolName, String inputSummary, Supplier<T> supplier) {
        String cacheKey = toolName + "::" + inputSummary;
        if (responseCache.get().containsKey(cacheKey)) {
            @SuppressWarnings("unchecked")
            T cached = (T) responseCache.get().get(cacheKey);
            toolInvocationTracker.recordSuccess(toolName, inputSummary + " [cache_hit]", cached, 0.0);
            return cached;
        }
        long start = System.nanoTime();
        try {
            T result = supplier.get();
            responseCache.get().put(cacheKey, result);
            toolInvocationTracker.recordSuccess(toolName, inputSummary, result, elapsedMs(start));
            return result;
        } catch (RuntimeException exception) {
            toolInvocationTracker.recordFailure(toolName, inputSummary, exception, elapsedMs(start));
            throw exception;
        }
    }

    private double elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000.0;
    }

    private int incrementCounter(String toolName) {
        Map<String, Integer> currentCounters = counters.get();
        int next = currentCounters.getOrDefault(toolName, 0) + 1;
        currentCounters.put(toolName, next);
        return next;
    }
}
