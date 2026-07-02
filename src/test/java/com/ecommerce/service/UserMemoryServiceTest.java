package com.ecommerce.service;

import com.ecommerce.model.Product;
import com.ecommerce.model.MemorySearchResultView;
import com.ecommerce.model.UserTaskMemoryRequest;
import com.ecommerce.model.UserMemoryView;
import com.ecommerce.model.UserProfile;
import com.ecommerce.repository.UserMemoryRecordRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@DataJpaTest
@Import(UserMemoryService.class)
class UserMemoryServiceTest {

    @Autowired
    private UserMemoryService userMemoryService;

    @Autowired
    private UserMemoryRecordRepository userMemoryRecordRepository;

    @Test
    void shouldPersistAndReadUserMemory() {
        UserMemoryView updated = userMemoryService.updateMemory(
                "user-memory-1",
                "recommend_product",
                Map.of(
                        "category", "tablet",
                        "pricePreference", "budget"
                ),
                List.of(
                        Product.builder().productId("P011").category("tablet").price(3499).build(),
                        Product.builder().productId("P006").category("tablet").price(2499).build()
                )
        );

        assertEquals(1, userMemoryRecordRepository.count());
        assertEquals("tablet", updated.getPreferredCategory());
        assertEquals(0.0, updated.getPriceMin());
        assertEquals(4000.0, updated.getPriceMax());
        assertEquals("recommend_product", updated.getLastIntent());

        UserMemoryView loaded = userMemoryService.getByUserId("user-memory-1");
        assertEquals("tablet", loaded.getPreferredCategory());
        assertEquals("recommend_product", loaded.getLastIntent());
    }

    @Test
    void shouldEnrichProfileWithMemory() {
        UserProfile enriched = userMemoryService.enrichProfile(
                UserProfile.builder()
                        .userId("user-memory-2")
                        .preferredCategories(List.of("smartphone"))
                        .priceRange(new double[]{0, 8000})
                        .build(),
                UserMemoryView.builder()
                        .userId("user-memory-2")
                        .preferredCategory("tablet")
                        .priceMin(0.0)
                        .priceMax(4000.0)
                        .lastIntent("recommend_product")
                        .build()
        );

        assertEquals("tablet", enriched.getPreferredCategories().get(0));
        assertTrue(enriched.getPreferredCategories().contains("smartphone"));
        assertEquals(0.0, enriched.getPriceRange()[0]);
        assertEquals(4000.0, enriched.getPriceRange()[1]);
    }

    @Test
    void shouldClearConflictingPreferenceOnDislikeFeedback() {
        userMemoryService.updateMemory(
                "user-memory-3",
                "recommend_product",
                Map.of("category", "headphones"),
                List.of(
                        Product.builder().productId("P003").category("headphones").price(1899).build()
                )
        );

        UserMemoryView updated = userMemoryService.applyFeedback(
                "user-memory-3",
                "headphones",
                1899.0,
                "dislike"
        );

        assertEquals("feedback_dislike", updated.getLastIntent());
        assertEquals(null, updated.getPreferredCategory());
        assertEquals(null, updated.getPriceMin());
        assertEquals(null, updated.getPriceMax());
    }

    @Test
    void shouldSearchMemoryByRelevance() {
        userMemoryService.applyFeedback("user-memory-4", "tablet", 3499.0, "like");
        userMemoryService.rememberTask("user-memory-4", UserTaskMemoryRequest.builder()
                .workflow("after_sales")
                .goal("Track tablet warranty status")
                .status("OPEN")
                .outcomeSummary("Need to verify warranty policy")
                .nextAction("Check order warranty")
                .importance(0.9)
                .build());

        List<MemorySearchResultView> results = userMemoryService.searchMemory("user-memory-4", "tablet warranty", 5);

        assertTrue(results.size() > 0);
        assertTrue(results.get(0).getRelevanceScore() > 0.0);
        assertTrue(results.stream().anyMatch(result -> result.getValue().contains("tablet")));
    }

    @Test
    void shouldForgetAllUserMemory() {
        userMemoryService.applyFeedback("user-memory-5", "laptop", 6999.0, "like");
        userMemoryService.rememberTask("user-memory-5", UserTaskMemoryRequest.builder()
                .workflow("compare")
                .goal("Compare laptop options")
                .status("OPEN")
                .outcomeSummary("Comparison started")
                .build());

        userMemoryService.forgetUserMemory("user-memory-5");

        UserMemoryView memory = userMemoryService.getByUserId("user-memory-5");
        assertEquals(null, memory.getPreferredCategory());
        assertTrue(userMemoryService.searchMemory("user-memory-5", "", 10).isEmpty());
    }
}
