package com.ecommerce.agent;

import com.ecommerce.model.AgentResult;
import com.ecommerce.model.Product;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryAgentTest {

    private final Executor directExecutor = Runnable::run;

    @Test
    void shouldFilterUnavailableProductsAndCreateAlerts() {
        InventoryAgent agent = new InventoryAgent(directExecutor);

        List<Product> products = List.of(
                Product.builder().productId("P1").name("A").stock(0).tags(List.of("flagship")).build(),
                Product.builder().productId("P2").name("B").stock(40).tags(List.of("flagship")).build(),
                Product.builder().productId("P3").name("C").stock(120).tags(List.of("office")).build()
        );

        AgentResult result = agent.runAsync(Map.of("products", products)).join();

        @SuppressWarnings("unchecked")
        List<String> available = (List<String>) result.getData().get("available_products");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> alerts = (List<Map<String, Object>>) result.getData().get("low_stock_alerts");

        assertEquals(List.of("P2", "P3"), available);
        assertEquals(1, alerts.size());
        assertTrue(result.isSuccess());
    }
}
