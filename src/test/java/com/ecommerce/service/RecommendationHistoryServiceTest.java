package com.ecommerce.service;

import com.ecommerce.model.AgentResult;
import com.ecommerce.model.Product;
import com.ecommerce.model.RecommendationHistoryResponse;
import com.ecommerce.model.RecommendationRequest;
import com.ecommerce.model.RecommendationResponse;
import com.ecommerce.repository.RecommendationRequestRecordRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ActiveProfiles("test")
@DataJpaTest
@Import({RecommendationHistoryService.class, RecommendationHistoryServiceTest.TestConfig.class})
class RecommendationHistoryServiceTest {

    @Autowired
    private RecommendationHistoryService recommendationHistoryService;

    @Autowired
    private RecommendationRequestRecordRepository repository;

    @Test
    void shouldPersistAndReadRecommendationHistory() {
        RecommendationRequest request = RecommendationRequest.builder()
                .userId("user-77")
                .scene("homepage")
                .numItems(1)
                .build();

        RecommendationResponse response = RecommendationResponse.builder()
                .requestId("req-history-1")
                .userId("user-77")
                .products(List.of(
                        Product.builder()
                                .productId("P100")
                                .name("Demo Product")
                                .category("accessory")
                                .price(199.0)
                                .brand("Demo")
                                .sellerId("S10")
                                .stock(88)
                                .score(0.91)
                                .tags(List.of("portable", "new"))
                                .build()
                ))
                .marketingCopies(List.of(Map.of(
                        "product_id", "P100",
                        "copy", "A compact choice for everyday convenience."
                )))
                .experimentGroup("control")
                .agentResults(Map.of(
                        "intent", AgentResult.builder()
                                .agentName("intent")
                                .success(true)
                                .latencyMs(3.2)
                                .confidence(0.95)
                                .build(),
                        "user_profile", AgentResult.builder()
                                .agentName("user_profile")
                                .success(false)
                                .latencyMs(1500.0)
                                .error("Agent execution timed out")
                                .confidence(0.0)
                                .build()
                ))
                .totalLatencyMs(32.5)
                .timestamp(Instant.parse("2026-05-03T06:00:00Z"))
                .build();

        recommendationHistoryService.saveRecommendation(request, response);

        assertEquals(1, repository.count());

        RecommendationHistoryResponse history = recommendationHistoryService.getByRequestId("req-history-1");
        assertEquals("user-77", history.getUserId());
        assertEquals("homepage", history.getScene());
        assertEquals(1, history.getItems().size());
        assertEquals("P100", history.getItems().get(0).getProduct().getProductId());
        assertEquals(88, history.getItems().get(0).getProduct().getStock());
        assertEquals("A compact choice for everyday convenience.", history.getItems().get(0).getMarketingCopy());
        assertEquals(List.of("portable", "new"), history.getItems().get(0).getProduct().getTags());
        assertEquals(2, history.getTraces().size());
        assertEquals("intent", history.getTraces().get(0).getAgentName());
        assertEquals("intent", history.getTraces().get(0).getStage());
        assertEquals("SUCCESS", history.getTraces().get(0).getStatus());
        assertEquals("user_profile", history.getTraces().get(1).getAgentName());
        assertEquals("user_profile", history.getTraces().get(1).getStage());
        assertEquals("FALLBACK", history.getTraces().get(1).getStatus());
        assertEquals("Agent execution timed out", history.getTraces().get(1).getErrorMessage());
        assertEquals(2, recommendationHistoryService.getTracesByRequestId("req-history-1").size());
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
