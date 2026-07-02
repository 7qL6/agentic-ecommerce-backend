package com.ecommerce.service;

import com.ecommerce.model.AgentResult;
import com.ecommerce.model.Product;
import com.ecommerce.model.UserFeedbackRequest;
import com.ecommerce.model.UserFeedbackResponse;
import com.ecommerce.model.RecommendationRequest;
import com.ecommerce.model.RecommendationResponse;
import com.ecommerce.repository.RecommendationRequestRecordRepository;
import com.ecommerce.repository.UserFeedbackRecordRepository;
import com.ecommerce.repository.UserMemoryRecordRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ActiveProfiles("test")
@DataJpaTest
@Import({
        RecommendationHistoryService.class,
        UserMemoryService.class,
        UserFeedbackService.class,
        UserFeedbackServiceTest.TestConfig.class
})
class UserFeedbackServiceTest {

    @Autowired
    private RecommendationHistoryService recommendationHistoryService;

    @Autowired
    private UserFeedbackService userFeedbackService;

    @Autowired
    private UserFeedbackRecordRepository userFeedbackRecordRepository;

    @Autowired
    private UserMemoryRecordRepository userMemoryRecordRepository;

    @Test
    void shouldPersistFeedbackAndUpdateMemory() {
        recommendationHistoryService.saveRecommendation(
                RecommendationRequest.builder()
                        .userId("feedback-user-1")
                        .scene("homepage")
                        .numItems(1)
                        .build(),
                RecommendationResponse.builder()
                        .requestId("feedback-req-1")
                        .userId("feedback-user-1")
                        .products(List.of(
                                Product.builder()
                                        .productId("P011")
                                        .name("iPad Mini A17")
                                        .category("tablet")
                                        .price(3499.0)
                                        .brand("Apple")
                                        .sellerId("S01")
                                        .stock(280)
                                        .build()
                        ))
                        .marketingCopies(List.of())
                        .experimentGroup("control")
                        .agentResults(Map.of(
                                "intent", AgentResult.builder().agentName("intent").success(true).build()
                        ))
                        .totalLatencyMs(25.0)
                        .timestamp(Instant.parse("2026-05-04T04:10:00Z"))
                        .build()
        );

        UserFeedbackResponse response = userFeedbackService.submit(UserFeedbackRequest.builder()
                .userId("feedback-user-1")
                .requestId("feedback-req-1")
                .productId("P011")
                .feedbackType("like")
                .build());

        assertEquals(1, userFeedbackRecordRepository.count());
        assertEquals(1, userMemoryRecordRepository.count());
        assertEquals("like", response.getFeedbackType());
        assertEquals("tablet", response.getUpdatedMemory().getPreferredCategory());
        assertEquals("feedback_like", response.getUpdatedMemory().getLastIntent());
        assertEquals(1999.0, response.getUpdatedMemory().getPriceMin());
        assertEquals(4999.0, response.getUpdatedMemory().getPriceMax());
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
