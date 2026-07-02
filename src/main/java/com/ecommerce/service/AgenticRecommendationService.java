package com.ecommerce.service;

import com.ecommerce.model.AgenticRecommendationItem;
import com.ecommerce.model.AgenticRecommendationRequest;
import com.ecommerce.model.AgenticRecommendationResponse;
import com.ecommerce.model.IntentRecognitionRequest;
import com.ecommerce.model.IntentRecognitionResponse;
import com.ecommerce.model.Product;
import com.ecommerce.model.ToolInvocationView;
import com.ecommerce.model.UserMemoryView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AgenticRecommendationService {

    private static final Pattern BUDGET_PATTERN = Pattern.compile("(\\d{3,5})");
    private static final Map<String, Double> SOFT_BUDGET_CAPS = Map.of(
            "tablet", 4000.0,
            "headphones", 3000.0,
            "smartphone", 6000.0,
            "monitor", 4000.0,
            "accessory", 1000.0,
            "laptop", 8000.0
    );

    private static final String SYSTEM_PROMPT = """
            You are an e-commerce recommendation agent that must decide which tools to call.

            Your responsibilities:
            1. Detect the user intent.
            2. Call get_user_memory exactly once for the profile snapshot.
            3. Call retrieve_relevant_memory once when personalization can affect the answer.
            4. Call search_products once with your best constraints. Only call it a second time if the first result set is clearly insufficient.
            5. Call retrieve_knowledge_context only for shortlisted recommendation candidates, and avoid more than 2 total knowledge retrieval calls.
            6. Call compare_products only when the user is explicitly comparing options.
            7. Never call the same tool repeatedly with the same arguments.
            8. Stop calling tools once you have enough evidence to answer.
            9. Return structured JSON only.

            Tool usage guidance:
            - Canonical product categories for search_products are: smartphone, tablet, headphones, accessory, laptop, monitor.
            - If the user says Chinese categories such as 平板, 手机, 耳机, 配件, 笔记本, map them to the canonical English category before searching.
            - retrieve_relevant_memory returns episodic and semantic user memory facts.
            - retrieve_knowledge_context is the RAG tool. It retrieves and reranks chunked product specs, review summaries, buying guides, and FAQ knowledge.
            - MCP tools are prefixed with mcp_ and represent external business capabilities.
            - Use mcp_inventory_query when real-time stock can change the final recommendation.
            - Use mcp_promotion_query when the user asks for discounts, coupons, campaigns, or budget-sensitive choices.
            - Use mcp_order_lookup and mcp_customer_ticket for delivery, return, refund, warranty, invoice, or after-sales tasks.
            - Use mcp_web_search only when local product knowledge is insufficient or the user asks for fresh external information.
            - If product tags already show evidence such as notes, study, office, or value, prefer using those tags directly in your reasoning instead of extra knowledge lookups.
            - Prefer limit=3 when you already have enough candidates.

            Supported intent labels:
            - product_recommend
            - product_compare
            - product_knowledge

            Return JSON with this schema:
            {
              "intent": "product_recommend",
              "userNeedSummary": "The user wants a note-taking tablet around 4000 RMB.",
              "reasoningStyle": "tool-calling",
              "recommendations": [
                {
                  "productId": "P011",
                  "reason": "Portable tablet with note-taking friendly positioning and a budget fit."
                }
              ]
            }

            Keep recommendations concise and grounded in tool outputs.
            Do not add markdown fences, explanations, or any text before or after the JSON object.
            """;

    private final ChatClient chatClient;
    private final RecommendationToolset recommendationToolset;
    private final ToolInvocationTracker toolInvocationTracker;
    private final IntentRecognitionService intentRecognitionService;
    private final UserMemoryService userMemoryService;
    private final ProductCatalogService productCatalogService;
    private final ProductKnowledgeService productKnowledgeService;
    private final ObjectMapper objectMapper;
    private final boolean mockLlmEnabled;
    private final String apiKey;

    public AgenticRecommendationService(
            ChatClient.Builder chatClientBuilder,
            RecommendationToolset recommendationToolset,
            ToolInvocationTracker toolInvocationTracker,
            IntentRecognitionService intentRecognitionService,
            UserMemoryService userMemoryService,
            ProductCatalogService productCatalogService,
            ProductKnowledgeService productKnowledgeService,
            ObjectMapper objectMapper,
            @Value("${app.llm.mock-enabled:true}") boolean mockLlmEnabled,
            @Value("${spring.ai.openai.api-key:}") String apiKey) {
        this.chatClient = chatClientBuilder.build();
        this.recommendationToolset = recommendationToolset;
        this.toolInvocationTracker = toolInvocationTracker;
        this.intentRecognitionService = intentRecognitionService;
        this.userMemoryService = userMemoryService;
        this.productCatalogService = productCatalogService;
        this.productKnowledgeService = productKnowledgeService;
        this.objectMapper = objectMapper;
        this.mockLlmEnabled = mockLlmEnabled;
        this.apiKey = apiKey;
    }

    public AgenticRecommendationResponse recommend(AgenticRecommendationRequest request) {
        IntentRecognitionResponse intent = intentRecognitionService.recognize(AgenticRecommendationRequestToIntentRequestMapper.map(request));
        if (shouldUseFastPath(intent, request.getQueryText())) {
            return recommendWithFastPath(request, intent);
        }
        if (shouldUseLlm()) {
            try {
                return recommendWithToolCalling(request, intent);
            } catch (Exception exception) {
                return recommendWithFallback(request, intent, "fallback-after-tool-error");
            }
        }
        return recommendWithFallback(request, intent, "fallback");
    }

    private AgenticRecommendationResponse recommendWithToolCalling(AgenticRecommendationRequest request, IntentRecognitionResponse intent) {
        toolInvocationTracker.start();
        recommendationToolset.resetSession();
        String rawResponse = chatClient.prompt()
                .system(SYSTEM_PROMPT)
                .user("""
                        userId: %s
                        user query: %s
                        """.formatted(request.getUserId(), request.getQueryText()))
                .tools(recommendationToolset)
                .call()
                .content();
        ToolCallingLlmResponse llmResponse = parseToolCallingResponse(rawResponse);

        List<ToolInvocationView> toolTraces = toolInvocationTracker.snapshotAndClear();
        List<String> usedTools = deduplicateToolCalls(toolTraces);
        List<String> productIds = llmResponse == null || llmResponse.recommendations() == null
                ? List.of()
                : llmResponse.recommendations().stream().map(ToolCallingRecommendation::productId).toList();
        List<Product> products = productCatalogService.getByIds(productIds);

        List<AgenticRecommendationItem> recommendations = new ArrayList<>();
        for (ToolCallingRecommendation recommendation : llmResponse.recommendations()) {
            Product product = products.stream()
                    .filter(candidate -> Objects.equals(candidate.getProductId(), recommendation.productId()))
                    .findFirst()
                    .orElse(null);
            if (product != null) {
                recommendations.add(AgenticRecommendationItem.builder()
                        .product(product)
                        .reason(recommendation.reason())
                        .build());
            }
        }
        recommendations = applyRecommendationGuards(request, intent, userMemoryService.getByUserId(request.getUserId()), recommendations);

        return AgenticRecommendationResponse.builder()
                .userId(request.getUserId())
                .queryText(request.getQueryText())
                .intent(Objects.requireNonNullElse(llmResponse.intent(), "product_recommend"))
                .userNeedSummary(Objects.requireNonNullElse(llmResponse.userNeedSummary(), request.getQueryText()))
                .reasoningStyle(Objects.requireNonNullElse(llmResponse.reasoningStyle(), "tool-calling"))
                .memorySnapshot(userMemoryService.getByUserId(request.getUserId()))
                .usedTools(usedTools)
                .toolTraces(toolTraces)
                .recommendations(recommendations)
                .build();
    }

    private AgenticRecommendationResponse recommendWithFastPath(AgenticRecommendationRequest request, IntentRecognitionResponse intent) {
        toolInvocationTracker.start();
        recommendationToolset.resetSession();

        UserMemoryView memory = recommendationToolset.getUserMemory(request.getUserId());
        Double budget = resolveBudgetCap(request.getQueryText(), intent, memory);
        String category = stringSlot(intent, "category");
        if (category.isBlank()) {
            category = Objects.toString(memory.getPreferredCategory(), "");
        }
        String preferredBrand = stringSlot(intent, "preferredBrand");

        List<Product> products = recommendationToolset.searchProducts(category, 0.0, budget, preferredBrand, 3);
        if (products.isEmpty()) {
            products = recommendationToolset.searchProducts(category, 0.0, memory.getPriceMax(), preferredBrand, 3);
        }

        List<AgenticRecommendationItem> recommendations = shortlistForFastPath(products).stream()
                .map(product -> AgenticRecommendationItem.builder()
                        .product(product)
                        .reason(buildFastPathReason(product, request.getQueryText()))
                        .build())
                .toList();
        recommendations = applyRecommendationGuards(request, intent, memory, recommendations);

        List<ToolInvocationView> toolTraces = toolInvocationTracker.snapshotAndClear();
        List<String> usedTools = deduplicateToolCalls(toolTraces);

        return AgenticRecommendationResponse.builder()
                .userId(request.getUserId())
                .queryText(request.getQueryText())
                .intent("product_recommend")
                .userNeedSummary("Resolved a straightforward recommendation request through a fast tool-planning path.")
                .reasoningStyle("tool-calling-fast-path")
                .memorySnapshot(memory)
                .usedTools(usedTools)
                .toolTraces(toolTraces)
                .recommendations(recommendations)
                .build();
    }

    private ToolCallingLlmResponse parseToolCallingResponse(String rawResponse) {
        String jsonPayload = extractJsonPayload(rawResponse);
        try {
            return objectMapper.readValue(jsonPayload, ToolCallingLlmResponse.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Failed to parse tool-calling response: " + jsonPayload, exception);
        }
    }

    private AgenticRecommendationResponse recommendWithFallback(AgenticRecommendationRequest request, IntentRecognitionResponse intent, String reasoningStyle) {
        toolInvocationTracker.start();
        recommendationToolset.resetSession();
        UserMemoryView memory = recommendationToolset.getUserMemory(request.getUserId());
        Double budget = resolveBudgetCap(request.getQueryText(), intent, memory);
        Double priceMin = budget == null ? memory.getPriceMin() : 0.0;
        Double priceMax = budget == null
                ? memory.getPriceMax()
                : budget;

        String category = stringSlot(intent, "category");
        if (category.isBlank()) {
            category = Objects.toString(memory.getPreferredCategory(), "");
        }
        String preferredBrand = stringSlot(intent, "preferredBrand");

        List<Product> products = recommendationToolset.searchProducts(category, priceMin, priceMax, preferredBrand, 3);
        List<String> knowledge = recommendationToolset.searchProductKnowledge(category.isBlank() ? request.getQueryText() : category);

        List<AgenticRecommendationItem> recommendations = products.stream()
                .map(product -> AgenticRecommendationItem.builder()
                        .product(product)
                        .reason(buildFallbackReason(product, knowledge))
                        .build())
                .toList();
        recommendations = applyRecommendationGuards(request, intent, memory, recommendations);

        List<ToolInvocationView> toolTraces = toolInvocationTracker.snapshotAndClear();
        List<String> usedTools = deduplicateToolCalls(toolTraces);

        return AgenticRecommendationResponse.builder()
                .userId(request.getUserId())
                .queryText(request.getQueryText())
                .intent("product_recommend")
                .userNeedSummary("Detected recommendation intent with lightweight tool orchestration fallback.")
                .reasoningStyle(reasoningStyle)
                .memorySnapshot(memory)
                .usedTools(usedTools)
                .toolTraces(toolTraces)
                .recommendations(recommendations)
                .build();
    }

    private List<Product> shortlistForFastPath(List<Product> products) {
        return products.stream()
                .sorted(Comparator
                        .comparing((Product product) -> product.getTags().contains("notes") ? 0 : 1)
                        .thenComparing(product -> product.getTags().contains("study") ? 0 : 1)
                        .thenComparing(Product::getPrice))
                .limit(2)
                .toList();
    }

    private String buildFastPathReason(Product product, String queryText) {
        String scenarioHint = normalize(queryText);
        String knowledgeQuery = product.getName() + " " + summarizeKnowledgeNeed(scenarioHint);
        List<String> knowledge = recommendationToolset.retrieveKnowledgeContext(knowledgeQuery, 1);
        String grounding = knowledge.isEmpty() ? "" : " " + knowledge.get(0);
        return product.getName() + " (" + (int) product.getPrice() + " RMB) matches the current category and budget constraints."
                + grounding;
    }

    private String buildFallbackReason(Product product, List<String> knowledge) {
        String base = product.getName() + " fits the current request because it matches category "
                + product.getCategory() + " and sits around " + (int) product.getPrice() + " RMB.";
        String snippet = knowledge.stream()
                .filter(item -> item.toLowerCase(Locale.ROOT).contains(product.getName().toLowerCase(Locale.ROOT)))
                .findFirst()
                .orElse("");
        return snippet.isBlank() ? base : base + " " + snippet;
    }

    private List<AgenticRecommendationItem> applyRecommendationGuards(
            AgenticRecommendationRequest request,
            IntentRecognitionResponse intent,
            UserMemoryView memory,
            List<AgenticRecommendationItem> recommendations) {
        Double budget = resolveBudgetCap(request.getQueryText(), intent, memory);
        String category = stringSlot(intent, "category");
        List<AgenticRecommendationItem> guarded = recommendations.stream()
                .filter(item -> budget == null || item.getProduct().getPrice() <= budget)
                .filter(item -> category.isBlank() || category.equalsIgnoreCase(item.getProduct().getCategory()))
                .toList();

        if (!guarded.isEmpty()) {
            return guarded;
        }
        return recommendations;
    }

    private String stringSlot(IntentRecognitionResponse response, String key) {
        Object value = response.getSlots().get(key);
        return value instanceof String text ? text : "";
    }

    private Double extractBudget(String queryText) {
        Matcher matcher = BUDGET_PATTERN.matcher(queryText);
        if (!matcher.find()) {
            return null;
        }
        return Double.parseDouble(matcher.group(1));
    }

    static Double inferSoftBudgetCap(String queryText, String pricePreference, String category) {
        if (!"budget".equals(pricePreference)) {
            return null;
        }
        String normalizedCategory = category == null ? "" : category.trim().toLowerCase(Locale.ROOT);
        Double categoryCap = SOFT_BUDGET_CAPS.get(normalizedCategory);
        if (categoryCap != null) {
            return categoryCap;
        }

        String normalizedQuery = queryText == null ? "" : queryText.trim().toLowerCase(Locale.ROOT);
        if (normalizedQuery.contains("平板") || normalizedQuery.contains("tablet") || normalizedQuery.contains("ipad")) {
            return SOFT_BUDGET_CAPS.get("tablet");
        }
        if (normalizedQuery.contains("耳机") || normalizedQuery.contains("headphone") || normalizedQuery.contains("airpods")) {
            return SOFT_BUDGET_CAPS.get("headphones");
        }
        if (normalizedQuery.contains("显示器") || normalizedQuery.contains("monitor")) {
            return SOFT_BUDGET_CAPS.get("monitor");
        }
        if (normalizedQuery.contains("充电器") || normalizedQuery.contains("accessory")) {
            return SOFT_BUDGET_CAPS.get("accessory");
        }
        if (normalizedQuery.contains("手机") || normalizedQuery.contains("smartphone") || normalizedQuery.contains("iphone")) {
            return SOFT_BUDGET_CAPS.get("smartphone");
        }
        return null;
    }

    private Double resolveBudgetCap(String queryText, IntentRecognitionResponse intent, UserMemoryView memory) {
        Double explicitBudget = extractBudget(queryText);
        if (explicitBudget != null) {
            return explicitBudget;
        }

        String pricePreference = stringSlot(intent, "pricePreference");
        String category = stringSlot(intent, "category");
        Double inferredBudget = inferSoftBudgetCap(queryText, pricePreference, category);
        if (inferredBudget != null) {
            return inferredBudget;
        }

        if (memory != null && memory.getPriceMax() != null) {
            String preferredCategory = Objects.toString(memory.getPreferredCategory(), "");
            if (category.isBlank() || preferredCategory.isBlank() || category.equalsIgnoreCase(preferredCategory)) {
                return memory.getPriceMax();
            }
        }
        return null;
    }

    private boolean shouldUseLlm() {
        return !mockLlmEnabled && apiKey != null && !apiKey.isBlank() && !apiKey.contains("your_api_key_here");
    }

    private boolean shouldUseFastPath(IntentRecognitionResponse intent, String queryText) {
        String normalized = normalize(queryText);
        if (!"recommend_product".equals(intent.getIntent())) {
            return false;
        }
        if (normalized.contains("对比") || normalized.contains("比较")) {
            return false;
        }
        if (normalized.contains("还是") || normalized.contains("怎么选") || normalized.contains("参数")) {
            return false;
        }
        return !stringSlot(intent, "category").isBlank()
                || extractBudget(queryText) != null
                || "budget".equals(stringSlot(intent, "pricePreference"));
    }

    private String summarizeKnowledgeNeed(String normalizedQuery) {
        if (normalizedQuery.contains("记笔记") || normalizedQuery.contains("notes")) {
            return "note-taking tablet";
        }
        if (normalizedQuery.contains("办公") || normalizedQuery.contains("office")) {
            return "office productivity";
        }
        if (normalizedQuery.contains("通勤")) {
            return "portable commuting";
        }
        return "product fit";
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private List<String> deduplicateToolCalls(List<ToolInvocationView> toolCalls) {
        return toolCalls.stream()
                .map(ToolInvocationView::getToolName)
                .collect(java.util.stream.Collectors.collectingAndThen(
                        java.util.stream.Collectors.toCollection(LinkedHashSet::new),
                        ArrayList::new
                ));
    }

    static String extractJsonPayload(String rawResponse) {
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new IllegalArgumentException("Tool-calling response was empty");
        }

        int start = rawResponse.indexOf('{');
        if (start < 0) {
            throw new IllegalArgumentException("Tool-calling response did not contain a JSON object");
        }

        boolean inString = false;
        boolean escaping = false;
        int depth = 0;
        for (int index = start; index < rawResponse.length(); index++) {
            char current = rawResponse.charAt(index);
            if (escaping) {
                escaping = false;
                continue;
            }
            if (current == '\\') {
                escaping = true;
                continue;
            }
            if (current == '"') {
                inString = !inString;
                continue;
            }
            if (inString) {
                continue;
            }
            if (current == '{') {
                depth++;
            } else if (current == '}') {
                depth--;
                if (depth == 0) {
                    return rawResponse.substring(start, index + 1);
                }
            }
        }

        throw new IllegalArgumentException("Tool-calling response contained an incomplete JSON object");
    }

    private record ToolCallingLlmResponse(
            String intent,
            String userNeedSummary,
            String reasoningStyle,
            List<ToolCallingRecommendation> recommendations) {
    }

    private record ToolCallingRecommendation(String productId, String reason) {
    }

    private static final class AgenticRecommendationRequestToIntentRequestMapper {
        private static IntentRecognitionRequest map(AgenticRecommendationRequest request) {
            return IntentRecognitionRequest.builder()
                    .queryText(request.getQueryText())
                    .scene("homepage")
                    .build();
        }
    }
}
