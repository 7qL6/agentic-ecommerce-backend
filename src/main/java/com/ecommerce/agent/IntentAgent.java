package com.ecommerce.agent;

import com.ecommerce.model.AgentResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight intent classification and slot extraction for natural-language requests.
 * Uses rules first and falls back to the LLM when the rule result is weak.
 */
@Component
public class IntentAgent extends BaseAgent {

    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d{1,2})");

    private static final String SYSTEM_PROMPT = """
            You are an e-commerce intent recognition agent.
            Classify the user's request into one of:
            - recommend_product
            - query_history
            - query_experiment
            - check_health

            Extract slots when possible:
            - scene: homepage, search, campaign, detail
            - numItems: integer 1-20
            - category: smartphone, headphones, tablet, laptop, monitor, accessory
            - preferredBrand: Apple, Huawei, Xiaomi, Sony, Dell, Anker, Logitech
            - pricePreference: budget, premium

            Return JSON only, with this schema:
            {
              "intent": "recommend_product",
              "confidence": 0.91,
              "slots": {
                "scene": "homepage",
                "numItems": 3,
                "category": "tablet",
                "preferredBrand": "Apple",
                "pricePreference": "budget"
              }
            }
            Do not include markdown fences.
            """;

    private static final Map<String, List<String>> CATEGORY_KEYWORDS = Map.of(
            "smartphone", List.of("\u624b\u673a", "iphone", "huawei", "mate", "smartphone"),
            "headphones", List.of("\u8033\u673a", "headphone", "airpods", "sony wh", "xm"),
            "tablet", List.of("\u5e73\u677f", "tablet", "ipad", "pad"),
            "laptop", List.of("\u7b14\u8bb0\u672c", "laptop", "\u7535\u8111"),
            "monitor", List.of("\u663e\u793a\u5668", "monitor"),
            "accessory", List.of("\u5145\u7535\u5668", "\u9f20\u6807", "\u952e\u76d8", "accessory", "charger")
    );

    private static final Map<String, List<String>> BRAND_KEYWORDS = Map.of(
            "Apple", List.of("\u82f9\u679c", "apple", "iphone", "ipad", "airpods"),
            "Huawei", List.of("\u534e\u4e3a", "huawei"),
            "Xiaomi", List.of("\u5c0f\u7c73", "xiaomi"),
            "Sony", List.of("sony", "\u7d22\u5c3c"),
            "Dell", List.of("dell"),
            "Anker", List.of("anker"),
            "Logitech", List.of("logitech", "\u7f57\u6280")
    );

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;
    private final boolean mockLlmEnabled;
    private final String apiKey;

    @Autowired
    public IntentAgent(
            ChatClient.Builder chatClientBuilder,
            @Qualifier("agentTaskExecutor") Executor executor,
            ObjectMapper objectMapper,
            @Value("${app.llm.mock-enabled:true}") boolean mockLlmEnabled,
            @Value("${spring.ai.openai.api-key:}") String apiKey) {
        super("intent", executor, 12.0, 1);
        this.chatClient = chatClientBuilder.build();
        this.objectMapper = objectMapper;
        this.mockLlmEnabled = mockLlmEnabled;
        this.apiKey = apiKey;
    }

    IntentAgent(Executor executor) {
        super("intent", executor, 12.0, 1);
        this.chatClient = null;
        this.objectMapper = new ObjectMapper();
        this.mockLlmEnabled = true;
        this.apiKey = "";
    }

    @Override
    protected AgentResult execute(Map<String, Object> params) throws Exception {
        String queryText = String.valueOf(params.getOrDefault("queryText", "")).trim();
        String scene = String.valueOf(params.getOrDefault("scene", "homepage")).trim();
        if (queryText.isEmpty()) {
            throw new IllegalArgumentException("queryText must not be blank");
        }

        IntentSnapshot ruleSnapshot = inferWithRules(queryText, scene);
        IntentSnapshot finalSnapshot = ruleSnapshot;

        if (shouldUseLlm() && shouldReviewWithLlm(ruleSnapshot, queryText)) {
            IntentSnapshot llmSnapshot = inferWithLlm(queryText, scene, ruleSnapshot);
            if (llmSnapshot != null) {
                finalSnapshot = mergeSnapshots(ruleSnapshot, llmSnapshot);
            }
        }

        Map<String, Object> data = new HashMap<>();
        data.put("intent", finalSnapshot.intent());
        data.put("slots", finalSnapshot.slots());
        data.put("routing_hint", routingHint(finalSnapshot.intent()));
        data.put("strategy", finalSnapshot.strategy());

        return AgentResult.builder()
                .agentName(name)
                .success(true)
                .data(data)
                .confidence(finalSnapshot.confidence())
                .build();
    }

    @Override
    protected AgentResult fallback(double latencyMs, Exception exception) {
        Map<String, Object> data = new HashMap<>();
        data.put("intent", "recommend_product");
        data.put("slots", Map.of());
        data.put("routing_hint", "recommendation_orchestrator");
        data.put("strategy", "fallback");
        data.put("error_detail", exception != null ? exception.getMessage() : "unknown error");

        return AgentResult.builder()
                .agentName(name)
                .success(false)
                .latencyMs(latencyMs)
                .error(exception != null ? exception.getMessage() : "unknown error")
                .confidence(0.0)
                .data(data)
                .build();
    }

    private IntentSnapshot inferWithRules(String queryText, String scene) {
        String normalized = queryText.toLowerCase(Locale.ROOT);
        Map<String, Object> slots = new LinkedHashMap<>();
        slots.put("scene", inferScene(normalized, scene));
        extractNumItems(normalized).ifPresent(numItems -> slots.put("numItems", numItems));

        String category = matchKeyword(normalized, CATEGORY_KEYWORDS);
        if (category != null) {
            slots.put("category", category);
        }

        String brand = matchKeyword(normalized, BRAND_KEYWORDS);
        if (brand != null) {
            slots.put("preferredBrand", brand);
        }

        String pricePreference = inferPricePreference(normalized);
        if (pricePreference != null) {
            slots.put("pricePreference", pricePreference);
        }

        String intent = inferIntent(normalized);
        double confidence = estimateConfidence(intent, slots);
        return new IntentSnapshot(intent, confidence, slots, "rule");
    }

    private IntentSnapshot inferWithLlm(String queryText, String scene, IntentSnapshot ruleSnapshot) {
        try {
            String response = chatClient.prompt()
                    .system(SYSTEM_PROMPT)
                    .user("""
                            User request: %s
                            Current scene: %s
                            Rule-based guess: %s
                            """.formatted(queryText, scene, objectMapper.writeValueAsString(Map.of(
                            "intent", ruleSnapshot.intent(),
                            "confidence", ruleSnapshot.confidence(),
                            "slots", ruleSnapshot.slots()
                    ))))
                    .call()
                    .content();

            String cleaned = stripMarkdownFence(response);
            Map<String, Object> parsed = objectMapper.readValue(cleaned, new TypeReference<>() {
            });

            String intent = String.valueOf(parsed.getOrDefault("intent", ruleSnapshot.intent()));
            double confidence = toDouble(parsed.get("confidence"), Math.max(ruleSnapshot.confidence(), 0.70));

            @SuppressWarnings("unchecked")
            Map<String, Object> rawSlots = (Map<String, Object>) parsed.getOrDefault("slots", Map.of());
            Map<String, Object> normalizedSlots = normalizeSlots(rawSlots, scene);

            return new IntentSnapshot(intent, confidence, normalizedSlots, "rule+llm");
        } catch (Exception exception) {
            log.warn("Intent LLM fallback failed: {}", exception.getMessage());
            return null;
        }
    }

    private IntentSnapshot mergeSnapshots(IntentSnapshot ruleSnapshot, IntentSnapshot llmSnapshot) {
        Map<String, Object> mergedSlots = new LinkedHashMap<>(ruleSnapshot.slots());
        mergedSlots.putAll(llmSnapshot.slots());

        String mergedIntent = llmSnapshot.intent() == null || llmSnapshot.intent().isBlank()
                ? ruleSnapshot.intent()
                : llmSnapshot.intent();
        double mergedConfidence = Math.max(ruleSnapshot.confidence(), llmSnapshot.confidence());

        return new IntentSnapshot(mergedIntent, mergedConfidence, mergedSlots, llmSnapshot.strategy());
    }

    private Map<String, Object> normalizeSlots(Map<String, Object> rawSlots, String fallbackScene) {
        Map<String, Object> slots = new LinkedHashMap<>();
        Object scene = rawSlots.get("scene");
        slots.put("scene", scene instanceof String value && !value.isBlank() ? value : fallbackScene);

        Object numItems = rawSlots.get("numItems");
        if (numItems instanceof Number number && number.intValue() >= 1 && number.intValue() <= 20) {
            slots.put("numItems", number.intValue());
        }

        copyIfNonBlank(rawSlots, slots, "category");
        copyIfNonBlank(rawSlots, slots, "preferredBrand");
        copyIfNonBlank(rawSlots, slots, "pricePreference");
        return slots;
    }

    private void copyIfNonBlank(Map<String, Object> source, Map<String, Object> target, String key) {
        Object value = source.get(key);
        if (value instanceof String text && !text.isBlank()) {
            target.put(key, text);
        }
    }

    private String inferIntent(String normalized) {
        if (containsAny(normalized, "\u5386\u53f2", "\u8bb0\u5f55", "requestid", "\u4e0a\u6b21")) {
            return "query_history";
        }
        if (containsAny(normalized, "\u5b9e\u9a8c", "ab", "a/b", "\u5206\u7ec4", "bucket")) {
            return "query_experiment";
        }
        if (containsAny(normalized, "\u5065\u5eb7", "\u72b6\u6001", "\u670d\u52a1", "health")) {
            return "check_health";
        }
        return "recommend_product";
    }

    private String inferScene(String normalized, String fallbackScene) {
        if (containsAny(normalized, "\u641c\u7d22", "search")) {
            return "search";
        }
        if (containsAny(normalized, "\u6d3b\u52a8", "campaign", "\u4fc3\u9500")) {
            return "campaign";
        }
        if (containsAny(normalized, "\u8be6\u60c5\u9875", "detail")) {
            return "detail";
        }
        return fallbackScene == null || fallbackScene.isBlank() ? "homepage" : fallbackScene;
    }

    private Optional<Integer> extractNumItems(String normalized) {
        Matcher matcher = NUMBER_PATTERN.matcher(normalized);
        if (!matcher.find()) {
            return Optional.empty();
        }
        int numItems = Integer.parseInt(matcher.group(1));
        if (numItems < 1 || numItems > 20) {
            return Optional.empty();
        }
        return Optional.of(numItems);
    }

    private String inferPricePreference(String normalized) {
        if (containsAny(normalized, "\u4fbf\u5b9c", "\u6027\u4ef7\u6bd4", "\u5212\u7b97", "\u7701\u94b1", "budget")) {
            return "budget";
        }
        if (containsAny(normalized, "\u9ad8\u7aef", "\u65d7\u8230", "premium", "\u9876\u914d")) {
            return "premium";
        }
        return null;
    }

    private String matchKeyword(String normalized, Map<String, List<String>> dictionary) {
        for (Map.Entry<String, List<String>> entry : dictionary.entrySet()) {
            for (String keyword : entry.getValue()) {
                if (normalized.contains(keyword.toLowerCase(Locale.ROOT))) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    private boolean containsAny(String normalized, String... keywords) {
        for (String keyword : keywords) {
            if (normalized.contains(keyword.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private String routingHint(String intent) {
        return switch (intent) {
            case "query_history" -> "history_service";
            case "query_experiment" -> "experiment_endpoint";
            case "check_health" -> "health_endpoint";
            default -> "recommendation_orchestrator";
        };
    }

    private double estimateConfidence(String intent, Map<String, Object> slots) {
        double score = "recommend_product".equals(intent) ? 0.80 : 0.90;
        if (slots.containsKey("category")) {
            score += 0.05;
        }
        if (slots.containsKey("preferredBrand")) {
            score += 0.03;
        }
        if (slots.containsKey("pricePreference")) {
            score += 0.03;
        }
        if (slots.containsKey("numItems")) {
            score += 0.02;
        }
        return Math.min(score, 0.98);
    }

    private boolean shouldReviewWithLlm(IntentSnapshot snapshot, String queryText) {
        if (snapshot.confidence() < 0.86) {
            return true;
        }
        if (!"recommend_product".equals(snapshot.intent())) {
            return false;
        }
        return queryText.length() >= 8 && snapshot.slots().size() <= 2;
    }

    private boolean shouldUseLlm() {
        return !mockLlmEnabled && apiKey != null && !apiKey.isBlank() && !apiKey.contains("your_api_key_here");
    }

    private String stripMarkdownFence(String raw) {
        String cleaned = raw.trim();
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.substring(cleaned.indexOf('\n') + 1);
            cleaned = cleaned.substring(0, cleaned.lastIndexOf("```"));
        }
        return cleaned;
    }

    private double toDouble(Object value, double fallback) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return fallback;
    }

    private record IntentSnapshot(String intent, double confidence, Map<String, Object> slots, String strategy) {
    }
}
