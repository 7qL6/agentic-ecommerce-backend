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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

/**
 * Product retrieval and reranking agent.
 */
@Component
public class ProductRecAgent extends BaseAgent {

    private static final List<Product> MOCK_PRODUCTS = List.of(
            Product.builder().productId("P001").name("iPhone 16 Pro").category("smartphone").price(7999).brand("Apple").sellerId("S01").stock(500).tags(List.of("flagship", "new")).build(),
            Product.builder().productId("P002").name("Huawei Mate 70").category("smartphone").price(5999).brand("Huawei").sellerId("S02").stock(300).tags(List.of("flagship", "domestic")).build(),
            Product.builder().productId("P003").name("AirPods Pro 3").category("headphones").price(1899).brand("Apple").sellerId("S01").stock(1000).tags(List.of("noise_canceling", "wireless")).build(),
            Product.builder().productId("P004").name("Sony WH-1000XM6").category("headphones").price(2499).brand("Sony").sellerId("S03").stock(200).tags(List.of("over_ear", "noise_canceling")).build(),
            Product.builder().productId("P005").name("iPad Air M3").category("tablet").price(4799).brand("Apple").sellerId("S01").stock(400).tags(List.of("study", "office")).build(),
            Product.builder().productId("P006").name("Xiaomi Pad 7 Pro").category("tablet").price(2499).brand("Xiaomi").sellerId("S04").stock(600).tags(List.of("value", "entertainment")).build(),
            Product.builder().productId("P007").name("Anker 140W Charger").category("accessory").price(399).brand("Anker").sellerId("S05").stock(2000).tags(List.of("fast_charge", "portable")).build(),
            Product.builder().productId("P008").name("Aurora X Laptop").category("laptop").price(6999).brand("Aurora").sellerId("S06").stock(150).tags(List.of("gaming", "performance")).build(),
            Product.builder().productId("P009").name("Dell U2724D Monitor").category("monitor").price(3299).brand("Dell").sellerId("S07").stock(80).tags(List.of("2k", "office")).build(),
            Product.builder().productId("P010").name("Logitech MX Master 3S").category("accessory").price(749).brand("Logitech").sellerId("S08").stock(500).tags(List.of("wireless", "office")).build(),
            Product.builder().productId("P011").name("iPad Mini A17").category("tablet").price(3499).brand("Apple").sellerId("S01").stock(280).tags(List.of("portable", "study")).build(),
            Product.builder().productId("P012").name("Huawei MatePad Air").category("tablet").price(2899).brand("Huawei").sellerId("S02").stock(360).tags(List.of("office", "value")).build()
    );

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;
    private final boolean mockLlmEnabled;
    private final boolean llmRerankEnabled;
    private final String apiKey;

    public ProductRecAgent(
            ChatClient.Builder chatClientBuilder,
            @Qualifier("agentTaskExecutor") Executor executor,
            ObjectMapper objectMapper,
            @Value("${app.llm.mock-enabled:true}") boolean mockLlmEnabled,
            @Value("${app.agent.product-rec.llm-rerank-enabled:false}") boolean llmRerankEnabled,
            @Value("${spring.ai.openai.api-key:}") String apiKey) {
        super("product_rec", executor, 2.0, 1);
        this.chatClient = chatClientBuilder.build();
        this.objectMapper = objectMapper;
        this.mockLlmEnabled = mockLlmEnabled;
        this.llmRerankEnabled = llmRerankEnabled;
        this.apiKey = apiKey;
    }

    @Override
    protected AgentResult execute(Map<String, Object> params) {
        UserProfile profile = (UserProfile) params.get("userProfile");
        int numItems = ((Number) params.getOrDefault("numItems", 10)).intValue();
        @SuppressWarnings("unchecked")
        Map<String, Object> intentSlots = (Map<String, Object>) params.getOrDefault("intentSlots", Map.of());
        String desiredCategory = stringSlot(intentSlots, "category");
        String preferredBrand = stringSlot(intentSlots, "preferredBrand");
        String pricePreference = stringSlot(intentSlots, "pricePreference");

        List<Product> candidates = recall(profile, numItems * 2, intentSlots);
        List<String> rankedIds = shouldUseMockLlm()
                ? heuristicRerank(profile, candidates, numItems, intentSlots)
                : llmRerank(profile, candidates, numItems, intentSlots);

        Map<String, Product> idMap = candidates.stream()
                .collect(Collectors.toMap(Product::getProductId, product -> product, (left, right) -> left));

        List<Product> finalProducts = rankedIds.stream()
                .filter(idMap::containsKey)
                .map(idMap::get)
                .collect(Collectors.toList());

        finalProducts = enforceIntentOrdering(finalProducts, candidates, numItems, intentSlots);

        List<Product> selectedProducts = finalProducts;
        if (selectedProducts.size() < numItems) {
            candidates.stream()
                    .filter(product -> selectedProducts.stream().noneMatch(selected -> selected.getProductId().equals(product.getProductId())))
                    .limit(numItems - selectedProducts.size())
                    .forEach(selectedProducts::add);
        }

        Map<String, Object> data = new HashMap<>();
        data.put("products", selectedProducts);
        data.put("recall_strategy", shouldUseMockLlm() ? "catalog+heuristic" : "catalog+llm_rerank");
        data.put("candidate_count", candidates.size());
        data.put("applied_intent_hints", Map.of(
                "category", desiredCategory,
                "preferredBrand", preferredBrand,
                "pricePreference", pricePreference
        ));

        return AgentResult.builder()
                .agentName(name)
                .success(true)
                .data(data)
                .confidence(0.80)
                .build();
    }

    private List<Product> recall(UserProfile profile, int limit, Map<String, Object> intentSlots) {
        List<Product> candidates = new ArrayList<>(MOCK_PRODUCTS);
        Set<String> preferred = new HashSet<>();
        if (profile != null && profile.getPreferredCategories() != null) {
            preferred.addAll(profile.getPreferredCategories());
        }
        String desiredCategory = stringSlot(intentSlots, "category");
        String preferredBrand = stringSlot(intentSlots, "preferredBrand");
        String pricePreference = stringSlot(intentSlots, "pricePreference");
        if (!desiredCategory.isBlank()) {
            preferred.add(desiredCategory);
        }

        List<Product> prioritized = new ArrayList<>();
        if (!desiredCategory.isBlank() && !preferredBrand.isBlank()) {
            prioritized.addAll(candidates.stream()
                    .filter(product -> desiredCategory.equals(product.getCategory()) && preferredBrand.equals(product.getBrand()))
                    .toList());
        }
        if (!desiredCategory.isBlank()) {
            prioritized.addAll(candidates.stream()
                    .filter(product -> desiredCategory.equals(product.getCategory()) && !prioritized.contains(product))
                    .toList());
        }
        if (!preferredBrand.isBlank()) {
            prioritized.addAll(candidates.stream()
                    .filter(product -> preferredBrand.equals(product.getBrand()) && !prioritized.contains(product))
                    .toList());
        }
        if ("budget".equals(pricePreference)) {
            prioritized.addAll(candidates.stream()
                    .filter(product -> product.getPrice() <= 4000 && !prioritized.contains(product))
                    .toList());
        }
        if ("premium".equals(pricePreference)) {
            prioritized.addAll(candidates.stream()
                    .filter(product -> product.getPrice() >= 5000 && !prioritized.contains(product))
                    .toList());
        }

        prioritized.addAll(candidates.stream()
                .filter(product -> !prioritized.contains(product))
                .sorted(Comparator.comparing((Product product) -> preferred.contains(product.getCategory())).reversed())
                .toList());

        return prioritized.subList(0, Math.min(limit, prioritized.size()));
    }

    private List<String> llmRerank(UserProfile profile, List<Product> candidates, int numItems, Map<String, Object> intentSlots) {
        if (profile == null || profile.getPriceRange() == null) {
            return candidates.stream().map(Product::getProductId).limit(numItems).collect(Collectors.toList());
        }
        try {
            String prompt = String.format(
                    "Choose the best %d product IDs for preferred categories %s, intent hints %s and price range %.0f-%.0f. Return a JSON array only.\n%s",
                    numItems,
                    profile.getPreferredCategories(),
                    intentSlots,
                    profile.getPriceRange()[0],
                    profile.getPriceRange()[1],
                    candidates.stream()
                            .map(product -> product.getProductId() + ":" + product.getName() + "(" + product.getCategory() + "," + product.getPrice() + ")")
                            .collect(Collectors.joining("\n"))
            );
            String response = chatClient.prompt().user(prompt).call().content();
            String cleaned = response.trim();
            if (cleaned.startsWith("```")) {
                cleaned = cleaned.substring(cleaned.indexOf('\n') + 1);
                cleaned = cleaned.substring(0, cleaned.lastIndexOf("```"));
            }
            return objectMapper.readValue(cleaned, new TypeReference<>() {
            });
        } catch (Exception exception) {
            log.warn("LLM rerank failed, using default order: {}", exception.getMessage());
            return candidates.stream().map(Product::getProductId).limit(numItems).collect(Collectors.toList());
        }
    }

    private List<String> heuristicRerank(UserProfile profile, List<Product> candidates, int numItems, Map<String, Object> intentSlots) {
        Map<String, Double> scores = new HashMap<>();
        Set<String> preferredCategories = profile == null || profile.getPreferredCategories() == null
                ? Set.of()
                : new HashSet<>(profile.getPreferredCategories());
        String desiredCategory = stringSlot(intentSlots, "category");
        if (!desiredCategory.isBlank()) {
            preferredCategories = new HashSet<>(preferredCategories);
            preferredCategories.add(desiredCategory);
        }
        double minPrice = profile == null || profile.getPriceRange() == null ? 0 : profile.getPriceRange()[0];
        double maxPrice = profile == null || profile.getPriceRange() == null ? Double.MAX_VALUE : profile.getPriceRange()[1];
        String pricePreference = stringSlot(intentSlots, "pricePreference");
        String preferredBrand = stringSlot(intentSlots, "preferredBrand");

        for (Product product : candidates) {
            double score = 0.0;
            if (preferredCategories.contains(product.getCategory())) {
                score += 4.0;
            }
            if (!desiredCategory.isBlank() && desiredCategory.equals(product.getCategory())) {
                score += 3.0;
            } else if (!desiredCategory.isBlank()) {
                score -= 2.0;
            }
            if (product.getPrice() >= minPrice && product.getPrice() <= maxPrice) {
                score += 2.0;
            }
            if ("budget".equals(pricePreference) && product.getPrice() <= 4000) {
                score += 2.5;
            } else if ("budget".equals(pricePreference)) {
                score -= 1.5;
            }
            if ("premium".equals(pricePreference) && product.getPrice() >= 5000) {
                score += 2.5;
            } else if ("premium".equals(pricePreference)) {
                score -= 1.0;
            }
            if (!preferredBrand.isBlank() && preferredBrand.equals(product.getBrand())) {
                score += 3.0;
            } else if (!preferredBrand.isBlank()) {
                score -= 1.0;
            }
            if (Objects.equals(product.getBrand(), "Apple")) {
                score += 0.5;
            }
            score += Math.min(product.getStock() / 1000.0, 1.0);
            scores.put(product.getProductId(), score);
        }

        return candidates.stream()
                .sorted(Comparator.comparingDouble((Product product) -> scores.get(product.getProductId())).reversed())
                .limit(numItems)
                .map(Product::getProductId)
                .collect(Collectors.toList());
    }

    private List<Product> enforceIntentOrdering(
            List<Product> rankedProducts,
            List<Product> candidates,
            int numItems,
            Map<String, Object> intentSlots) {
        String desiredCategory = stringSlot(intentSlots, "category");
        String preferredBrand = stringSlot(intentSlots, "preferredBrand");
        String pricePreference = stringSlot(intentSlots, "pricePreference");

        List<Product> ordered = new ArrayList<>(rankedProducts);
        if (!desiredCategory.isBlank()) {
            ordered.sort(Comparator
                    .comparing((Product product) -> desiredCategory.equals(product.getCategory())).reversed()
                    .thenComparing(product -> preferredBrand.equals(product.getBrand()), Comparator.reverseOrder())
                    .thenComparing(product -> matchesPricePreference(product, pricePreference), Comparator.reverseOrder())
                    .thenComparing(Product::getPrice));

            List<Product> sameCategory = ordered.stream()
                    .filter(product -> desiredCategory.equals(product.getCategory()))
                    .toList();
            if (sameCategory.size() >= numItems) {
                return new ArrayList<>(sameCategory.subList(0, numItems));
            }

            List<Product> additionalSameCategory = candidates.stream()
                    .filter(product -> desiredCategory.equals(product.getCategory()))
                    .filter(product -> ordered.stream().noneMatch(existing -> existing.getProductId().equals(product.getProductId())))
                    .sorted(intentAwareComparator(desiredCategory, preferredBrand, pricePreference))
                    .toList();
            ordered.addAll(additionalSameCategory);
            ordered.sort(intentAwareComparator(desiredCategory, preferredBrand, pricePreference));
        } else {
            ordered.sort(intentAwareComparator(desiredCategory, preferredBrand, pricePreference));
        }

        return ordered.stream()
                .distinct()
                .limit(numItems)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private Comparator<Product> intentAwareComparator(String desiredCategory, String preferredBrand, String pricePreference) {
        return Comparator
                .comparing((Product product) -> !desiredCategory.isBlank() && desiredCategory.equals(product.getCategory())).reversed()
                .thenComparing(product -> !preferredBrand.isBlank() && preferredBrand.equals(product.getBrand()), Comparator.reverseOrder())
                .thenComparing(product -> matchesPricePreference(product, pricePreference), Comparator.reverseOrder())
                .thenComparing(product -> "budget".equals(pricePreference) ? product.getPrice() : -product.getPrice());
    }

    private boolean matchesPricePreference(Product product, String pricePreference) {
        if ("budget".equals(pricePreference)) {
            return product.getPrice() <= 4000;
        }
        if ("premium".equals(pricePreference)) {
            return product.getPrice() >= 5000;
        }
        return true;
    }

    private boolean shouldUseMockLlm() {
        return !llmRerankEnabled || mockLlmEnabled || apiKey.isBlank() || apiKey.contains("your_api_key_here");
    }

    private String stringSlot(Map<String, Object> intentSlots, String key) {
        Object value = intentSlots.get(key);
        return value instanceof String text ? text : "";
    }
}
