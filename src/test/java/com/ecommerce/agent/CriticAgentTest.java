package com.ecommerce.agent;

import com.ecommerce.entity.UserFeedbackRecord;
import com.ecommerce.model.AgentResult;
import com.ecommerce.model.Product;
import com.ecommerce.model.UserMemoryView;
import com.ecommerce.repository.UserFeedbackRecordRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CriticAgentTest {

    private final Executor directExecutor = Runnable::run;

    @Test
    void shouldFilterInvalidProductsAndBackfillFallbackCopy() {
        UserFeedbackRecordRepository repository = mock(UserFeedbackRecordRepository.class);
        UserFeedbackRecord dislike = new UserFeedbackRecord();
        dislike.setUserId("user-1");
        dislike.setFeedbackType("dislike");
        dislike.setProductCategory("headphones");
        dislike.setCreatedAt(Instant.now());
        when(repository.findTop20ByUserIdAndFeedbackTypeOrderByCreatedAtDesc("user-1", "dislike"))
                .thenReturn(List.of(dislike));

        CriticAgent agent = new CriticAgent(directExecutor, repository);

        Product overBudget = Product.builder()
                .productId("P005")
                .name("iPad Air M3")
                .category("tablet")
                .price(4799.0)
                .stock(400)
                .build();
        Product disliked = Product.builder()
                .productId("P003")
                .name("AirPods Pro 3")
                .category("headphones")
                .price(1899.0)
                .stock(1000)
                .build();
        Product replacement1 = Product.builder()
                .productId("P011")
                .name("iPad Mini A17")
                .category("tablet")
                .price(3499.0)
                .stock(280)
                .build();
        Product replacement2 = Product.builder()
                .productId("P012")
                .name("Huawei MatePad Air")
                .category("tablet")
                .price(2899.0)
                .stock(360)
                .build();

        AgentResult result = agent.runAsync(Map.of(
                "userId", "user-1",
                "products", List.of(overBudget, disliked),
                "rankedProducts", List.of(overBudget, disliked, replacement1, replacement2),
                "marketingCopies", List.of(
                        Map.of("product_id", "P005", "copy", ""),
                        Map.of("product_id", "P003", "copy", "Headphone copy")
                ),
                "intentSlots", Map.of("category", "tablet"),
                "memoryView", UserMemoryView.builder()
                        .userId("user-1")
                        .priceMax(4000.0)
                        .build(),
                "requestedNumItems", 2
        )).join();

        @SuppressWarnings("unchecked")
        List<Product> products = (List<Product>) result.getData().get("products");
        @SuppressWarnings("unchecked")
        List<Map<String, String>> copies = (List<Map<String, String>>) result.getData().get("copies");
        @SuppressWarnings("unchecked")
        List<String> warnings = (List<String>) result.getData().get("warnings");

        assertEquals(List.of("P011", "P012"), products.stream().map(Product::getProductId).toList());
        assertEquals(2, copies.size());
        assertTrue(copies.stream().allMatch(copy -> !copy.get("copy").isBlank()));
        assertTrue(warnings.stream().anyMatch(text -> text.contains("exceeds budget")));
        assertTrue(warnings.stream().anyMatch(text -> text.contains("does not match required category tablet")));
    }

    @Test
    void shouldWarnWhenInsufficientValidProductsRemain() {
        UserFeedbackRecordRepository repository = mock(UserFeedbackRecordRepository.class);
        when(repository.findTop20ByUserIdAndFeedbackTypeOrderByCreatedAtDesc("user-2", "dislike"))
                .thenReturn(List.of());

        CriticAgent agent = new CriticAgent(directExecutor, repository);

        Product unavailable = Product.builder()
                .productId("P001")
                .name("Demo")
                .category("tablet")
                .price(1999.0)
                .stock(0)
                .build();

        AgentResult result = agent.runAsync(Map.of(
                "userId", "user-2",
                "products", List.of(unavailable),
                "rankedProducts", List.of(unavailable),
                "marketingCopies", List.of(),
                "intentSlots", Map.of("category", "tablet"),
                "requestedNumItems", 2
        )).join();

        @SuppressWarnings("unchecked")
        List<String> warnings = (List<String>) result.getData().get("warnings");
        @SuppressWarnings("unchecked")
        List<Product> products = (List<Product>) result.getData().get("products");

        assertTrue(products.isEmpty());
        assertTrue(warnings.stream().anyMatch(text -> text.contains("stock is 0")));
        assertTrue(warnings.stream().anyMatch(text -> text.contains("Only 0 valid products remained")));
    }

    @Test
    void shouldNotBackfillAcrossCategoryWhenCategoryIsLocked() {
        UserFeedbackRecordRepository repository = mock(UserFeedbackRecordRepository.class);
        when(repository.findTop20ByUserIdAndFeedbackTypeOrderByCreatedAtDesc("user-3", "dislike"))
                .thenReturn(List.of());

        CriticAgent agent = new CriticAgent(directExecutor, repository);

        Product overBudgetTablet = Product.builder()
                .productId("P011")
                .name("iPad Mini A17")
                .category("tablet")
                .price(3499.0)
                .stock(280)
                .build();
        Product withinBudgetTablet = Product.builder()
                .productId("P012")
                .name("Huawei MatePad Air")
                .category("tablet")
                .price(2899.0)
                .stock(360)
                .build();
        Product crossCategoryFallback = Product.builder()
                .productId("P003")
                .name("AirPods Pro 3")
                .category("headphones")
                .price(1899.0)
                .stock(1000)
                .build();

        AgentResult result = agent.runAsync(Map.of(
                "userId", "user-3",
                "products", List.of(overBudgetTablet, withinBudgetTablet, crossCategoryFallback),
                "rankedProducts", List.of(overBudgetTablet, withinBudgetTablet, crossCategoryFallback),
                "marketingCopies", List.of(),
                "intentSlots", Map.of("category", "tablet"),
                "memoryView", UserMemoryView.builder()
                        .userId("user-3")
                        .priceMax(2899.0)
                        .build(),
                "requestedNumItems", 3
        )).join();

        @SuppressWarnings("unchecked")
        List<Product> products = (List<Product>) result.getData().get("products");
        @SuppressWarnings("unchecked")
        List<String> warnings = (List<String>) result.getData().get("warnings");

        assertEquals(List.of("P012"), products.stream().map(Product::getProductId).toList());
        assertTrue(warnings.stream().anyMatch(text -> text.contains("does not match required category tablet")));
        assertTrue(warnings.stream().anyMatch(text -> text.contains("Only 1 valid products remained")));
    }

    @Test
    void shouldPreferQueryBudgetOverMemoryBudget() {
        UserFeedbackRecordRepository repository = mock(UserFeedbackRecordRepository.class);
        when(repository.findTop20ByUserIdAndFeedbackTypeOrderByCreatedAtDesc("user-4", "dislike"))
                .thenReturn(List.of());

        CriticAgent agent = new CriticAgent(directExecutor, repository);

        Product aboveQueryBudget = Product.builder()
                .productId("P011")
                .name("iPad Mini A17")
                .category("tablet")
                .price(3499.0)
                .stock(280)
                .build();

        AgentResult result = agent.runAsync(Map.of(
                "userId", "user-4",
                "queryText", "推荐一个学习用平板，预算3000",
                "products", List.of(aboveQueryBudget),
                "rankedProducts", List.of(aboveQueryBudget),
                "marketingCopies", List.of(),
                "intentSlots", Map.of("category", "tablet"),
                "memoryView", UserMemoryView.builder()
                        .userId("user-4")
                        .priceMax(4000.0)
                        .build(),
                "requestedNumItems", 1
        )).join();

        @SuppressWarnings("unchecked")
        List<Product> products = (List<Product>) result.getData().get("products");
        @SuppressWarnings("unchecked")
        List<String> warnings = (List<String>) result.getData().get("warnings");

        assertTrue(products.isEmpty());
        assertTrue(warnings.stream().anyMatch(text -> text.contains("exceeds budget 3000")));
    }
}
