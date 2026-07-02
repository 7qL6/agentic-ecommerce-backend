package com.ecommerce.agent;

import com.ecommerce.entity.UserFeedbackRecord;
import com.ecommerce.model.AgentResult;
import com.ecommerce.model.Product;
import com.ecommerce.model.UserMemoryView;
import com.ecommerce.model.UserProfile;
import com.ecommerce.repository.UserFeedbackRecordRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Final recommendation guardrail that validates and repairs low-quality output.
 */
@Component
public class CriticAgent extends BaseAgent {

    private static final Pattern BUDGET_PATTERN = Pattern.compile("(\\d{3,5})");

    private final UserFeedbackRecordRepository userFeedbackRecordRepository;

    public CriticAgent(
            @Qualifier("agentTaskExecutor") Executor executor,
            UserFeedbackRecordRepository userFeedbackRecordRepository) {
        super("critic", executor, 1.0, 1);
        this.userFeedbackRecordRepository = userFeedbackRecordRepository;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected AgentResult execute(Map<String, Object> params) {
        List<Product> currentProducts = (List<Product>) params.getOrDefault("products", List.of());
        List<Product> rankedProducts = (List<Product>) params.getOrDefault("rankedProducts", currentProducts);
        List<Map<String, String>> marketingCopies = (List<Map<String, String>>) params.getOrDefault("marketingCopies", List.of());
        Map<String, Object> intentSlots = (Map<String, Object>) params.getOrDefault("intentSlots", Map.of());
        UserMemoryView memoryView = (UserMemoryView) params.get("memoryView");
        UserProfile userProfile = (UserProfile) params.get("userProfile");
        String userId = Objects.toString(params.getOrDefault("userId", ""), "");
        int requestedNumItems = ((Number) params.getOrDefault("requestedNumItems", currentProducts.size())).intValue();
        String queryText = Objects.toString(params.getOrDefault("queryText", ""), "");

        double budgetMax = resolveBudgetMax(queryText, memoryView, userProfile);
        Set<String> dislikedCategories = resolveDislikedCategories(userId);
        String lockedCategory = resolveLockedCategory(intentSlots, memoryView, userProfile);
        Map<String, String> copyByProductId = marketingCopies.stream()
                .filter(item -> item.get("product_id") != null)
                .collect(Collectors.toMap(
                        item -> item.get("product_id"),
                        item -> item.getOrDefault("copy", ""),
                        (left, right) -> left,
                        HashMap::new
                ));

        List<String> warnings = new ArrayList<>();
        List<Product> repairedProducts = currentProducts.stream()
                .filter(product -> validateProduct(product, budgetMax, dislikedCategories, lockedCategory, warnings))
                .collect(Collectors.toCollection(ArrayList::new));

        if (repairedProducts.size() < requestedNumItems) {
            rankedProducts.stream()
                    .filter(product -> repairedProducts.stream().noneMatch(existing -> existing.getProductId().equals(product.getProductId())))
                    .filter(product -> validateProduct(product, budgetMax, dislikedCategories, lockedCategory, new ArrayList<>()))
                    .limit(requestedNumItems - repairedProducts.size())
                    .forEach(repairedProducts::add);
        }

        List<Map<String, String>> repairedCopies = repairedProducts.stream()
                .map(product -> {
                    String existing = copyByProductId.getOrDefault(product.getProductId(), "").trim();
                    if (existing.isBlank()) {
                        warnings.add("Marketing copy was empty for " + product.getProductId() + "; fallback copy applied.");
                        existing = fallbackCopy(product);
                    }
                    return Map.of(
                            "product_id", product.getProductId(),
                            "copy", existing
                    );
                })
                .toList();

        if (repairedProducts.size() < requestedNumItems) {
            warnings.add(String.format(
                    Locale.US,
                    "Only %d valid products remained after guardrail filtering; requested %d.",
                    repairedProducts.size(),
                    requestedNumItems
            ));
            if (repairedProducts.isEmpty()) {
                warnings.add("No safe recommendations remained after applying budget, category, and negative-feedback guardrails.");
            }
        }

        Map<String, Object> data = new HashMap<>();
        data.put("products", repairedProducts);
        data.put("copies", repairedCopies);
        data.put("warnings", dedupe(warnings));
        data.put("budgetMax", budgetMax);
        data.put("dislikedCategories", new ArrayList<>(dislikedCategories));
        data.put("lockedCategory", lockedCategory);
        data.put("guardrailTriggered", !warnings.isEmpty());

        return AgentResult.builder()
                .agentName(name)
                .success(true)
                .data(data)
                .confidence(warnings.isEmpty() ? 0.98 : 0.90)
                .build();
    }

    private boolean validateProduct(
            Product product,
            double budgetMax,
            Set<String> dislikedCategories,
            String lockedCategory,
            List<String> warnings) {
        if (product.getStock() <= 0) {
            warnings.add("Filtered " + product.getProductId() + " because stock is 0.");
            return false;
        }
        if (!lockedCategory.isBlank() && !normalize(product.getCategory()).equals(lockedCategory)) {
            warnings.add("Filtered " + product.getProductId() + " because category " + product.getCategory()
                    + " does not match required category " + lockedCategory + ".");
            return false;
        }
        if (budgetMax > 0 && product.getPrice() > budgetMax) {
            warnings.add(String.format(Locale.US,
                    "Filtered %s because price %.0f exceeds budget %.0f.",
                    product.getProductId(), product.getPrice(), budgetMax));
            return false;
        }
        if (dislikedCategories.contains(normalize(product.getCategory()))) {
            warnings.add("Filtered " + product.getProductId() + " because category " + product.getCategory() + " received dislike feedback.");
            return false;
        }
        return true;
    }

    private String resolveLockedCategory(Map<String, Object> intentSlots, UserMemoryView memoryView, UserProfile userProfile) {
        Object explicitCategory = intentSlots.get("category");
        if (explicitCategory instanceof String category && !category.isBlank()) {
            return normalize(category);
        }
        if (memoryView != null && memoryView.getPreferredCategory() != null && !memoryView.getPreferredCategory().isBlank()) {
            return normalize(memoryView.getPreferredCategory());
        }
        if (userProfile != null && userProfile.getPreferredCategories() != null && !userProfile.getPreferredCategories().isEmpty()) {
            return normalize(userProfile.getPreferredCategories().get(0));
        }
        return "";
    }

    private double resolveBudgetMax(String queryText, UserMemoryView memoryView, UserProfile userProfile) {
        Double queryBudget = extractBudget(queryText);
        if (queryBudget != null) {
            return queryBudget;
        }
        if (memoryView != null && memoryView.getPriceMax() != null) {
            return memoryView.getPriceMax();
        }
        if (userProfile != null && userProfile.getPriceRange() != null && userProfile.getPriceRange().length >= 2) {
            return userProfile.getPriceRange()[1];
        }
        return 0.0;
    }

    private Double extractBudget(String queryText) {
        if (queryText == null || queryText.isBlank()) {
            return null;
        }
        Matcher matcher = BUDGET_PATTERN.matcher(queryText);
        if (!matcher.find()) {
            return null;
        }
        return Double.parseDouble(matcher.group(1));
    }

    private Set<String> resolveDislikedCategories(String userId) {
        if (userId.isBlank()) {
            return Set.of();
        }
        return userFeedbackRecordRepository.findTop20ByUserIdAndFeedbackTypeOrderByCreatedAtDesc(userId, "dislike")
                .stream()
                .map(UserFeedbackRecord::getProductCategory)
                .filter(Objects::nonNull)
                .map(this::normalize)
                .collect(Collectors.toCollection(HashSet::new));
    }

    private List<String> dedupe(List<String> warnings) {
        return warnings.stream().distinct().toList();
    }

    private String normalize(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }

    private String fallbackCopy(Product product) {
        return product.getName() + " offers practical value for " + product.getCategory() + " needs with stable daily-use features.";
    }
}
