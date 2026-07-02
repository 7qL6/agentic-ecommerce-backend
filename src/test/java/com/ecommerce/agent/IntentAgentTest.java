package com.ecommerce.agent;

import com.ecommerce.model.AgentResult;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntentAgentTest {

    private final Executor directExecutor = Runnable::run;

    @Test
    void shouldClassifyRecommendationIntentAndExtractSlots() {
        IntentAgent agent = new IntentAgent(directExecutor);

        AgentResult result = agent.runAsync(Map.of(
                "queryText", "推荐3个便宜点的平板，优先苹果",
                "scene", "homepage"
        )).join();

        @SuppressWarnings("unchecked")
        Map<String, Object> slots = (Map<String, Object>) result.getData().get("slots");

        assertEquals("recommend_product", result.getData().get("intent"));
        assertEquals("tablet", slots.get("category"));
        assertEquals(3, slots.get("numItems"));
        assertEquals("budget", slots.get("pricePreference"));
        assertEquals("Apple", slots.get("preferredBrand"));
        assertTrue(result.getConfidence() >= 0.9);
    }

    @Test
    void shouldClassifyHistoryIntent() {
        IntentAgent agent = new IntentAgent(directExecutor);

        AgentResult result = agent.runAsync(Map.of(
                "queryText", "帮我查一下上次推荐历史记录",
                "scene", "homepage"
        )).join();

        assertEquals("query_history", result.getData().get("intent"));
        assertEquals("history_service", result.getData().get("routing_hint"));
    }
}
