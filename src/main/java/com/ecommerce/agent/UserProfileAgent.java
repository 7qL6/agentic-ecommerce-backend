package com.ecommerce.agent;

import com.ecommerce.model.AgentResult;
import com.ecommerce.model.UserProfile;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * Builds a lightweight user profile from recent shopping activity.
 */
@Component
public class UserProfileAgent extends BaseAgent {

    private static final String SYSTEM_PROMPT = """
            You are an e-commerce profiling agent.
            Return JSON with keys: segments, preferred_categories, price_range, rfm_score, real_time_tags.
            Do not include markdown fences.
            """;

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;
    private final boolean mockLlmEnabled;
    private final boolean llmEnabled;
    private final String apiKey;

    public UserProfileAgent(
            ChatClient.Builder chatClientBuilder,
            @Qualifier("agentTaskExecutor") Executor executor,
            ObjectMapper objectMapper,
            @Value("${app.llm.mock-enabled:true}") boolean mockLlmEnabled,
            @Value("${app.agent.user-profile.llm-enabled:false}") boolean llmEnabled,
            @Value("${spring.ai.openai.api-key:}") String apiKey) {
        super("user_profile", executor, 1.5, 1);
        this.chatClient = chatClientBuilder.build();
        this.objectMapper = objectMapper;
        this.mockLlmEnabled = mockLlmEnabled;
        this.llmEnabled = llmEnabled;
        this.apiKey = apiKey;
    }

    @Override
    protected AgentResult execute(Map<String, Object> params) throws Exception {
        String userId = Objects.toString(params.get("userId"), "").trim();
        if (userId.isEmpty()) {
            throw new IllegalArgumentException("userId must not be blank");
        }

        Map<String, Object> behavior = collectBehavior(userId);
        UserProfile profile;
        String rawAnalysis;

        if (shouldUseMockLlm()) {
            profile = buildRuleBasedProfile(userId, behavior);
            rawAnalysis = objectMapper.writeValueAsString(profile);
        } else {
            String response = chatClient.prompt()
                    .system(SYSTEM_PROMPT)
                    .user("User ID: " + userId + "\nBehavior: " + objectMapper.writeValueAsString(behavior))
                    .call()
                    .content();
            profile = parseProfile(userId, response);
            rawAnalysis = response;
        }

        Map<String, Object> data = new HashMap<>();
        data.put("raw_analysis", rawAnalysis);
        data.put("profile", profile);

        return AgentResult.builder()
                .agentName(name)
                .success(true)
                .data(data)
                .confidence(0.85)
                .build();
    }

    private Map<String, Object> collectBehavior(String userId) {
        Map<String, Object> behavior = new HashMap<>();
        behavior.put("user_id", userId);
        behavior.put("recent_views", List.of("smartphone", "headphones", "tablet"));
        behavior.put("recent_purchases", List.of("charger"));
        behavior.put("view_count_7d", 25);
        behavior.put("purchase_count_30d", 3);
        behavior.put("avg_order_amount", 299.0);
        return behavior;
    }

    private UserProfile buildRuleBasedProfile(String userId, Map<String, Object> behavior) {
        @SuppressWarnings("unchecked")
        List<String> recentViews = (List<String>) behavior.getOrDefault("recent_views", List.of());
        @SuppressWarnings("unchecked")
        List<String> recentPurchases = (List<String>) behavior.getOrDefault("recent_purchases", List.of());
        int viewCount = ((Number) behavior.getOrDefault("view_count_7d", 0)).intValue();
        int purchaseCount = ((Number) behavior.getOrDefault("purchase_count_30d", 0)).intValue();
        double averageOrderAmount = ((Number) behavior.getOrDefault("avg_order_amount", 0.0)).doubleValue();

        List<String> preferredCategories = new ArrayList<>(recentViews);
        recentPurchases.stream()
                .filter(category -> !preferredCategories.contains(category))
                .forEach(preferredCategories::add);

        List<String> segments = new ArrayList<>();
        if (viewCount >= 10) {
            segments.add("active");
        }
        if (averageOrderAmount < 500) {
            segments.add("price_sensitive");
        }
        if (purchaseCount >= 5) {
            segments.add("high_value");
        }
        if (segments.isEmpty()) {
            segments.add("new_user");
        }

        Map<String, Double> rfmScore = Map.of(
                "recency", Math.min(1.0, viewCount / 30.0),
                "frequency", Math.min(1.0, purchaseCount / 10.0),
                "monetary", Math.min(1.0, averageOrderAmount / 1000.0)
        );

        return UserProfile.builder()
                .userId(userId)
                .segments(segments)
                .preferredCategories(preferredCategories)
                .recentViews(recentViews)
                .recentPurchases(recentPurchases)
                .priceRange(new double[]{0, Math.max(1000.0, averageOrderAmount * 10)})
                .rfmScore(rfmScore)
                .realTimeTags(Map.of("traffic_window", "evening"))
                .build();
    }

    @SuppressWarnings("unchecked")
    private UserProfile parseProfile(String userId, String raw) {
        try {
            String cleaned = raw.trim();
            if (cleaned.startsWith("```")) {
                cleaned = cleaned.substring(cleaned.indexOf('\n') + 1);
                cleaned = cleaned.substring(0, cleaned.lastIndexOf("```"));
            }
            Map<String, Object> data = objectMapper.readValue(cleaned, Map.class);

            List<String> segments = (List<String>) data.getOrDefault("segments", List.of("active"));
            List<String> categories = (List<String>) data.getOrDefault("preferred_categories", List.of());
            List<?> priceRaw = (List<?>) data.getOrDefault("price_range", List.of(0, 10000));
            Map<String, Double> rfm = (Map<String, Double>) data.getOrDefault("rfm_score", Map.of());
            Map<String, Object> tags = (Map<String, Object>) data.getOrDefault("real_time_tags", Map.of());

            return UserProfile.builder()
                    .userId(userId)
                    .segments(segments)
                    .preferredCategories(categories)
                    .recentViews(List.of())
                    .recentPurchases(List.of())
                    .priceRange(new double[]{
                            ((Number) priceRaw.get(0)).doubleValue(),
                            priceRaw.size() > 1 ? ((Number) priceRaw.get(1)).doubleValue() : 10000
                    })
                    .rfmScore(rfm)
                    .realTimeTags(tags)
                    .build();
        } catch (Exception exception) {
            log.warn("Failed to parse profile for {}: {}", userId, exception.getMessage());
            return UserProfile.builder()
                    .userId(userId)
                    .segments(List.of("active"))
                    .preferredCategories(List.of("smartphone"))
                    .priceRange(new double[]{0, 5000})
                    .build();
        }
    }

    private boolean shouldUseMockLlm() {
        return !llmEnabled || mockLlmEnabled || apiKey.isBlank() || apiKey.contains("your_api_key_here");
    }
}
