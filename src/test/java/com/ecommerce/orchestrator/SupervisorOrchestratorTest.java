package com.ecommerce.orchestrator;

import com.ecommerce.agent.CriticAgent;
import com.ecommerce.agent.InventoryAgent;
import com.ecommerce.agent.IntentAgent;
import com.ecommerce.agent.MarketingCopyAgent;
import com.ecommerce.agent.ProductRecAgent;
import com.ecommerce.agent.UserProfileAgent;
import com.ecommerce.model.AgentResult;
import com.ecommerce.model.Product;
import com.ecommerce.model.RecommendationRequest;
import com.ecommerce.model.RecommendationResponse;
import com.ecommerce.model.UserProfile;
import com.ecommerce.service.ABTestService;
import com.ecommerce.service.RecommendationHistoryService;
import com.ecommerce.service.UserMemoryService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupervisorOrchestratorTest {

    @Test
    void shouldHandleNewUserWithoutMemoryWhenRunningCritic() {
        UserProfileAgent userProfileAgent = mock(UserProfileAgent.class);
        ProductRecAgent productRecAgent = mock(ProductRecAgent.class);
        MarketingCopyAgent marketingCopyAgent = mock(MarketingCopyAgent.class);
        InventoryAgent inventoryAgent = mock(InventoryAgent.class);
        IntentAgent intentAgent = mock(IntentAgent.class);
        CriticAgent criticAgent = mock(CriticAgent.class);
        ABTestService abTestService = mock(ABTestService.class);
        RecommendationHistoryService recommendationHistoryService = mock(RecommendationHistoryService.class);
        UserMemoryService userMemoryService = mock(UserMemoryService.class);

        SupervisorOrchestrator orchestrator = new SupervisorOrchestrator(
                userProfileAgent,
                productRecAgent,
                marketingCopyAgent,
                inventoryAgent,
                intentAgent,
                criticAgent,
                abTestService,
                recommendationHistoryService,
                userMemoryService
        );

        Product headphone1 = Product.builder()
                .productId("P003")
                .name("AirPods Pro 3")
                .category("headphones")
                .price(1899.0)
                .brand("Apple")
                .sellerId("S01")
                .stock(1000)
                .build();
        Product headphone2 = Product.builder()
                .productId("P004")
                .name("Sony WH-1000XM6")
                .category("headphones")
                .price(2499.0)
                .brand("Sony")
                .sellerId("S03")
                .stock(200)
                .build();

        when(intentAgent.runAsync(any())).thenReturn(java.util.concurrent.CompletableFuture.completedFuture(
                AgentResult.builder()
                        .agentName("intent")
                        .data(Map.of(
                                "intent", "recommend_product",
                                "slots", Map.of("category", "headphones", "numItems", 2)
                        ))
                        .build()
        ));
        when(abTestService.assign("new-user")).thenReturn(Map.of("group", "control"));
        when(userProfileAgent.runAsync(any())).thenReturn(java.util.concurrent.CompletableFuture.completedFuture(
                AgentResult.builder()
                        .agentName("user_profile")
                        .data(Map.of("profile", UserProfile.builder()
                                .userId("new-user")
                                .preferredCategories(List.of("headphones"))
                                .priceRange(new double[]{0, 3000})
                                .build()))
                        .build()
        ));
        when(productRecAgent.runAsync(any()))
                .thenReturn(java.util.concurrent.CompletableFuture.completedFuture(
                        AgentResult.builder()
                                .agentName("product_rec")
                                .data(Map.of("products", List.of(headphone1, headphone2)))
                                .build()
                ))
                .thenReturn(java.util.concurrent.CompletableFuture.completedFuture(
                        AgentResult.builder()
                                .agentName("product_rec")
                                .data(Map.of("products", List.of(headphone1, headphone2)))
                                .build()
                ));
        when(inventoryAgent.runAsync(any())).thenReturn(java.util.concurrent.CompletableFuture.completedFuture(
                AgentResult.builder()
                        .agentName("inventory")
                        .data(Map.of("available_products", List.of("P003", "P004")))
                        .build()
        ));
        when(marketingCopyAgent.runAsync(any())).thenReturn(java.util.concurrent.CompletableFuture.completedFuture(
                AgentResult.builder()
                        .agentName("marketing_copy")
                        .data(Map.of("copies", List.of(
                                Map.of("product_id", "P003", "copy", "copy-1"),
                                Map.of("product_id", "P004", "copy", "copy-2")
                        )))
                        .build()
        ));
        when(userMemoryService.findByUserId("new-user")).thenReturn(Optional.empty());
        when(userMemoryService.enrichProfile(any(), any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(criticAgent.runAsync(any())).thenReturn(java.util.concurrent.CompletableFuture.completedFuture(
                AgentResult.builder()
                        .agentName("critic")
                        .data(Map.of(
                                "products", List.of(headphone1, headphone2),
                                "copies", List.of(
                                        Map.of("product_id", "P003", "copy", "copy-1"),
                                        Map.of("product_id", "P004", "copy", "copy-2")
                                ),
                                "warnings", List.of()
                        ))
                        .build()
        ));

        RecommendationResponse response = orchestrator.recommend(RecommendationRequest.builder()
                .userId("new-user")
                .queryText("推荐2个耳机")
                .build());

        assertNotNull(response);
        assertEquals(2, response.getProducts().size());
        verify(criticAgent).runAsync(any());
        verify(userMemoryService, never()).findByUserId("missing-user");
    }
}
