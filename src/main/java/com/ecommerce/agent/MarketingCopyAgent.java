package com.ecommerce.agent;

import com.ecommerce.model.AgentResult;
import com.ecommerce.model.Product;
import com.ecommerce.model.UserProfile;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

/**
 * Generates short compliant marketing copy for recommendation cards.
 */
@Component
public class MarketingCopyAgent extends BaseAgent {

    private static final Map<String, String> TEMPLATES = Map.of(
            "new_user", "Write a welcoming, friendly copy that highlights a low-friction first purchase.",
            "high_value", "Write a premium copy that emphasizes product quality and brand value.",
            "price_sensitive", "Write a value-focused copy that highlights savings and practicality.",
            "active", "Write an energetic copy that highlights usage scenarios and product strengths.",
            "churn_risk", "Write a win-back copy that feels reassuring and benefits-driven."
    );

    private static final List<String> FORBIDDEN_WORDS = List.of(
            "best",
            "number one",
            "absolute",
            "100%",
            "permanent",
            "guaranteed"
    );

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;
    private final boolean mockLlmEnabled;
    private final boolean llmEnabled;
    private final int llmProductThreshold;
    private final String apiKey;

    public MarketingCopyAgent(
            ChatClient.Builder chatClientBuilder,
            @Qualifier("agentTaskExecutor") Executor executor,
            ObjectMapper objectMapper,
            @Value("${app.llm.mock-enabled:true}") boolean mockLlmEnabled,
            @Value("${app.agent.marketing-copy.llm-enabled:false}") boolean llmEnabled,
            @Value("${app.agent.marketing-copy.llm-product-threshold:2}") int llmProductThreshold,
            @Value("${spring.ai.openai.api-key:}") String apiKey) {
        super("marketing_copy", executor, 2.5, 1);
        this.chatClient = chatClientBuilder.build();
        this.objectMapper = objectMapper;
        this.mockLlmEnabled = mockLlmEnabled;
        this.llmEnabled = llmEnabled;
        this.llmProductThreshold = llmProductThreshold;
        this.apiKey = apiKey;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected AgentResult execute(Map<String, Object> params) {
        UserProfile profile = (UserProfile) params.get("userProfile");
        List<Product> products = (List<Product>) params.getOrDefault("products", List.of());

        if (products.isEmpty()) {
            return AgentResult.builder()
                    .agentName(name)
                    .success(true)
                    .data(Map.of("copies", List.of()))
                    .confidence(1.0)
                    .build();
        }

        String templateKey = selectTemplate(profile);
        List<Map<String, String>> copies = shouldUseMockLlm(products)
                ? buildRuleBasedCopies(profile, products)
                : parseCopies(generateWithLlm(templateKey, products));
        copies = copies.stream().map(this::complianceCheck).collect(Collectors.toList());

        Map<String, Object> data = new HashMap<>();
        data.put("copies", copies);
        data.put("template_used", templateKey);

        return AgentResult.builder()
                .agentName(name)
                .success(true)
                .data(data)
                .confidence(0.90)
                .build();
    }

    private String selectTemplate(UserProfile profile) {
        if (profile == null || profile.getSegments() == null) {
            return "active";
        }

        List<String> priority = List.of("new_user", "high_value", "churn_risk", "price_sensitive", "active");
        for (String segment : priority) {
            if (profile.getSegments().contains(segment)) {
                return segment;
            }
        }
        return "active";
    }

    private String generateWithLlm(String templateKey, List<Product> products) {
        String systemPrompt = TEMPLATES.getOrDefault(templateKey, TEMPLATES.get("active"))
                + " Generate 1 short copy per product and return a JSON array with product_id and copy.";

        String productInfo = products.stream()
                .map(product -> "ID:" + product.getProductId() + " " + product.getName() + " $" + product.getPrice() + " " + product.getTags())
                .collect(Collectors.joining("\n"));

        return chatClient.prompt()
                .system(systemPrompt)
                .user("Products:\n" + productInfo)
                .call()
                .content();
    }

    private List<Map<String, String>> buildRuleBasedCopies(UserProfile profile, List<Product> products) {
        String segment = profile == null || profile.getSegments() == null || profile.getSegments().isEmpty()
                ? "active"
                : profile.getSegments().get(0);

        return products.stream()
                .map(product -> Map.of(
                        "product_id", product.getProductId(),
                        "copy", "For " + segment + " shoppers: " + product.getName()
                                + " delivers strong value in " + product.getCategory()
                                + " with trusted features for daily use."
                ))
                .collect(Collectors.toList());
    }

    private List<Map<String, String>> parseCopies(String raw) {
        try {
            String cleaned = raw.trim();
            if (cleaned.startsWith("```")) {
                cleaned = cleaned.substring(cleaned.indexOf('\n') + 1);
                cleaned = cleaned.substring(0, cleaned.lastIndexOf("```"));
            }
            return objectMapper.readValue(cleaned, new TypeReference<>() {
            });
        } catch (Exception exception) {
            log.warn("Failed to parse copies: {}", exception.getMessage());
            return List.of();
        }
    }

    private Map<String, String> complianceCheck(Map<String, String> copyItem) {
        String text = copyItem.getOrDefault("copy", "");
        for (String word : FORBIDDEN_WORDS) {
            text = text.replace(word, "***");
        }
        Map<String, String> result = new HashMap<>(copyItem);
        result.put("copy", text);
        return result;
    }

    private boolean shouldUseMockLlm(List<Product> products) {
        return !llmEnabled
                || mockLlmEnabled
                || apiKey.isBlank()
                || apiKey.contains("your_api_key_here")
                || products.size() > llmProductThreshold;
    }
}
