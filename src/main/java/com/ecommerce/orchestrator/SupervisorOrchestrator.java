package com.ecommerce.orchestrator;

import com.ecommerce.agent.InventoryAgent;
import com.ecommerce.agent.IntentAgent;
import com.ecommerce.agent.MarketingCopyAgent;
import com.ecommerce.agent.ProductRecAgent;
import com.ecommerce.agent.CriticAgent;
import com.ecommerce.agent.UserProfileAgent;
import com.ecommerce.model.AgentResult;
import com.ecommerce.model.Product;
import com.ecommerce.model.RecommendationRequest;
import com.ecommerce.model.RecommendationResponse;
import com.ecommerce.model.UserMemoryView;
import com.ecommerce.model.UserProfile;
import com.ecommerce.service.ABTestService;
import com.ecommerce.service.RecommendationHistoryService;
import com.ecommerce.service.UserMemoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Coordinates profile analysis, retrieval, inventory checks, and copy generation.
 */
@Service
public class SupervisorOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(SupervisorOrchestrator.class);

    private final UserProfileAgent userProfileAgent;
    private final ProductRecAgent productRecAgent;
    private final MarketingCopyAgent marketingCopyAgent;
    private final InventoryAgent inventoryAgent;
    private final IntentAgent intentAgent;
    private final CriticAgent criticAgent;
    private final ABTestService abTestService;
    private final RecommendationHistoryService recommendationHistoryService;
    private final UserMemoryService userMemoryService;

    public SupervisorOrchestrator(
            UserProfileAgent userProfileAgent,
            ProductRecAgent productRecAgent,
            MarketingCopyAgent marketingCopyAgent,
            InventoryAgent inventoryAgent,
            IntentAgent intentAgent,
            CriticAgent criticAgent,
            ABTestService abTestService,
            RecommendationHistoryService recommendationHistoryService,
            UserMemoryService userMemoryService) {
        this.userProfileAgent = userProfileAgent;
        this.productRecAgent = productRecAgent;
        this.marketingCopyAgent = marketingCopyAgent;
        this.inventoryAgent = inventoryAgent;
        this.intentAgent = intentAgent;
        this.criticAgent = criticAgent;
        this.abTestService = abTestService;
        this.recommendationHistoryService = recommendationHistoryService;
        this.userMemoryService = userMemoryService;
    }

    public RecommendationResponse recommend(RecommendationRequest request) {
        String requestId = UUID.randomUUID().toString();
        long start = System.nanoTime();
        Map<String, AgentResult> agentResults = new HashMap<>();

        MDC.put("orchestratorRequestId", requestId);
        log.info("[Supervisor] start request={} user={}", requestId, request.getUserId());

        try {
            Map<String, Object> requestContext = new HashMap<>();
            if (request.getContext() != null) {
                requestContext.putAll(request.getContext());
            }

            Map<String, Object> intentSlots = Map.of();
            String queryText = request.getQueryText();
            if (queryText != null && !queryText.isBlank()) {
                AgentResult intentResult = intentAgent.runAsync(Map.of(
                        "queryText", queryText,
                        "scene", request.getScene(),
                        "context", requestContext
                )).join();
                agentResults.put("intent", intentResult);

                if (intentResult.getData() != null) {
                    requestContext.put("intent", intentResult.getData().getOrDefault("intent", "recommend_product"));
                    @SuppressWarnings("unchecked")
                    Map<String, Object> extractedSlots = (Map<String, Object>) intentResult.getData()
                            .getOrDefault("slots", Map.of());
                    intentSlots = extractedSlots;
                    requestContext.put("intent_slots", extractedSlots);
                }
            }

            int resolvedNumItems = resolveNumItems(request.getNumItems(), intentSlots);
            String resolvedScene = resolveScene(request.getScene(), intentSlots);
            RecommendationRequest effectiveRequest = request.toBuilder()
                    .scene(resolvedScene)
                    .numItems(resolvedNumItems)
                    .context(requestContext)
                    .build();

            String experimentGroup = abTestService.assign(request.getUserId()).getOrDefault("group", "control").toString();

            CompletableFuture<AgentResult> profileFuture = userProfileAgent.runAsync(
                    Map.of("userId", request.getUserId()));
            CompletableFuture<AgentResult> recFuture = productRecAgent.runAsync(
                    Map.of(
                            "numItems", effectiveRequest.getNumItems() * 2,
                            "intentSlots", intentSlots,
                            "scene", effectiveRequest.getScene()
                    ));

            CompletableFuture.allOf(profileFuture, recFuture).join();
            AgentResult profileResult = profileFuture.join();
            AgentResult recResult = recFuture.join();
            agentResults.put("user_profile", profileResult);
            agentResults.put("product_recall", recResult);

            UserProfile profile = profileResult.getData() != null
                    ? (UserProfile) profileResult.getData().getOrDefault("profile", new UserProfile())
                    : new UserProfile();
            UserMemoryView memoryView = userMemoryService.findByUserId(request.getUserId()).orElse(null);
            UserProfile effectiveProfile = userMemoryService.enrichProfile(profile, memoryView);

            @SuppressWarnings("unchecked")
            List<Product> rawProducts = recResult.getData() != null
                    ? (List<Product>) recResult.getData().getOrDefault("products", List.of())
                    : List.of();

            CompletableFuture<AgentResult> rerankFuture = productRecAgent.runAsync(
                    Map.of(
                            "userProfile", effectiveProfile,
                            "numItems", effectiveRequest.getNumItems(),
                            "intentSlots", intentSlots,
                            "scene", effectiveRequest.getScene()
                    ));
            CompletableFuture<AgentResult> inventoryFuture = inventoryAgent.runAsync(
                    Map.of("products", rawProducts));

            CompletableFuture.allOf(rerankFuture, inventoryFuture).join();
            AgentResult rerankResult = rerankFuture.join();
            AgentResult inventoryResult = inventoryFuture.join();
            agentResults.put("rerank", rerankResult);
            agentResults.put("inventory", inventoryResult);

            @SuppressWarnings("unchecked")
            List<Product> rankedProducts = rerankResult.getData() != null
                    ? (List<Product>) rerankResult.getData().getOrDefault("products", rawProducts)
                    : rawProducts;

            @SuppressWarnings("unchecked")
            List<String> availableIds = inventoryResult.getData() != null
                    ? (List<String>) inventoryResult.getData().getOrDefault("available_products", List.of())
                    : List.of();

            Set<String> availableSet = new HashSet<>(availableIds);
            List<Product> finalProducts = rankedProducts.stream()
                    .filter(product -> availableSet.contains(product.getProductId()))
                    .limit(effectiveRequest.getNumItems())
                    .collect(Collectors.toList());

            if (finalProducts.isEmpty()) {
                finalProducts = rankedProducts.stream()
                        .limit(effectiveRequest.getNumItems())
                        .collect(Collectors.toList());
            }

            AgentResult copyResult = marketingCopyAgent.runAsync(
                    Map.of("userProfile", effectiveProfile, "products", finalProducts)).join();
            agentResults.put("marketing_copy", copyResult);

            @SuppressWarnings("unchecked")
            List<Map<String, String>> copies = copyResult.getData() != null
                    ? (List<Map<String, String>>) copyResult.getData().getOrDefault("copies", List.of())
                    : List.of();

            Map<String, Object> criticParams = new HashMap<>();
            criticParams.put("userId", request.getUserId());
            criticParams.put("products", finalProducts);
            criticParams.put("rankedProducts", rankedProducts);
            criticParams.put("marketingCopies", copies);
            criticParams.put("intentSlots", intentSlots);
            criticParams.put("memoryView", memoryView);
            criticParams.put("userProfile", effectiveProfile);
            criticParams.put("requestedNumItems", effectiveRequest.getNumItems());
            criticParams.put("queryText", request.getQueryText());

            AgentResult criticResult = criticAgent.runAsync(criticParams).join();
            agentResults.put("critic", criticResult);

            @SuppressWarnings("unchecked")
            List<Product> guardedProducts = criticResult.getData() != null
                    ? (List<Product>) criticResult.getData().getOrDefault("products", finalProducts)
                    : finalProducts;
            @SuppressWarnings("unchecked")
            List<Map<String, String>> guardedCopies = criticResult.getData() != null
                    ? (List<Map<String, String>>) criticResult.getData().getOrDefault("copies", copies)
                    : copies;
            @SuppressWarnings("unchecked")
            List<String> guardrailWarnings = criticResult.getData() != null
                    ? (List<String>) criticResult.getData().getOrDefault("warnings", List.of())
                    : List.of();

            double totalLatency = (System.nanoTime() - start) / 1_000_000.0;
            log.info("[Supervisor] complete request={} latency={} ms products={}",
                    requestId, String.format(Locale.US, "%.1f", totalLatency), guardedProducts.size());

            RecommendationResponse response = RecommendationResponse.builder()
                    .requestId(requestId)
                    .userId(request.getUserId())
                    .products(guardedProducts)
                    .marketingCopies(guardedCopies)
                    .experimentGroup(experimentGroup)
                    .agentResults(agentResults)
                    .guardrailWarnings(guardrailWarnings)
                    .totalLatencyMs(totalLatency)
                    .build();
            String resolvedIntent = Objects.toString(requestContext.getOrDefault("intent", "recommend_product"), "recommend_product");
            userMemoryService.updateMemory(request.getUserId(), resolvedIntent, intentSlots, guardedProducts);
            recommendationHistoryService.saveRecommendation(effectiveRequest, response);
            return response;
        } finally {
            MDC.remove("orchestratorRequestId");
        }
    }

    private int resolveNumItems(int fallbackNumItems, Map<String, Object> intentSlots) {
        Object slotValue = intentSlots.get("numItems");
        if (slotValue instanceof Number number) {
            int resolved = number.intValue();
            if (resolved >= 1 && resolved <= 20) {
                return resolved;
            }
        }
        return fallbackNumItems;
    }

    private String resolveScene(String fallbackScene, Map<String, Object> intentSlots) {
        Object slotValue = intentSlots.get("scene");
        if (slotValue instanceof String scene && !scene.isBlank()) {
            return scene;
        }
        return Objects.requireNonNullElse(fallbackScene, "homepage");
    }
}
