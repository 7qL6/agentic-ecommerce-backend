package com.ecommerce.agent;

import com.ecommerce.model.AgentResult;
import com.ecommerce.model.Product;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProductRecAgentTest {

    private final Executor directExecutor = Runnable::run;

    @Test
    void shouldApplyIntentHintsToRecommendationRanking() {
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(mock(ChatClient.class));

        ProductRecAgent agent = new ProductRecAgent(
                builder,
                directExecutor,
                new ObjectMapper(),
                true,
                false,
                ""
        );

        AgentResult result = agent.runAsync(Map.of(
                "numItems", 3,
                "intentSlots", Map.of(
                        "category", "tablet",
                        "preferredBrand", "Apple",
                        "pricePreference", "budget"
                )
        )).join();

        @SuppressWarnings("unchecked")
        List<Product> products = (List<Product>) result.getData().get("products");

        assertEquals(3, products.size());
        assertEquals("tablet", products.get(0).getCategory());
        assertEquals("Apple", products.get(0).getBrand());
        assertTrue(products.stream().allMatch(product -> "tablet".equals(product.getCategory())));
    }
}
