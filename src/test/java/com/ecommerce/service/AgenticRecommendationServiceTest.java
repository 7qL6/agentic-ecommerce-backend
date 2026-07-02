package com.ecommerce.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgenticRecommendationServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldExtractJsonPayloadWhenModelAddsLeadingExplanation() throws Exception {
        String rawResponse = """
                Now I have clear results. Let me provide the recommendation.

                {
                  "intent": "product_recommend",
                  "userNeedSummary": "用户需要一台适合记笔记的平板电脑，预算大约4000元。",
                  "reasoningStyle": "tool-calling",
                  "recommendations": [
                    {
                      "productId": "P011",
                      "reason": "iPad Mini A17 售价3499元，在预算4000元以内。"
                    }
                  ]
                }
                """;

        String payload = AgenticRecommendationService.extractJsonPayload(rawResponse);
        JsonNode node = objectMapper.readTree(payload);

        assertThat(node.get("intent").asText()).isEqualTo("product_recommend");
        assertThat(node.get("reasoningStyle").asText()).isEqualTo("tool-calling");
        assertThat(node.get("recommendations")).hasSize(1);
        assertThat(node.get("recommendations").get(0).get("productId").asText()).isEqualTo("P011");
    }

    @Test
    void shouldInferSoftBudgetCapForBudgetTabletQuery() {
        Double cap = AgenticRecommendationService.inferSoftBudgetCap("推荐2个便宜点的苹果平板", "budget", "tablet");

        assertThat(cap).isEqualTo(4000.0);
    }
}
