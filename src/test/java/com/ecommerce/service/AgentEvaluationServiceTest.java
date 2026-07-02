package com.ecommerce.service;

import com.ecommerce.model.AgentEvaluationResponse;
import com.ecommerce.model.AgentEvaluationSample;
import com.ecommerce.model.AgenticRecommendationItem;
import com.ecommerce.model.AgenticRecommendationResponse;
import com.ecommerce.model.IntentRecognitionRequest;
import com.ecommerce.model.IntentRecognitionResponse;
import com.ecommerce.model.PlannerRouteRequest;
import com.ecommerce.model.PlannerRouteResponse;
import com.ecommerce.model.Product;
import com.ecommerce.model.RecommendationResponse;
import com.ecommerce.orchestrator.SupervisorOrchestrator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentEvaluationServiceTest {

    @Test
    void shouldAggregateEvaluationMetrics() {
        IntentRecognitionService intentRecognitionService = mock(IntentRecognitionService.class);
        PlannerRouterService plannerRouterService = mock(PlannerRouterService.class);
        AgenticRecommendationService agenticRecommendationService = mock(AgenticRecommendationService.class);
        SupervisorOrchestrator supervisorOrchestrator = mock(SupervisorOrchestrator.class);

        AgentEvaluationSample sample1 = AgentEvaluationSample.builder()
                .id("s1")
                .userId("u1")
                .queryText("推荐一个适合记笔记的平板")
                .expectedIntent("recommend_product")
                .expectedRoute("BUY_PRODUCT")
                .expectedCategory("tablet")
                .expectedBudgetMax(4000.0)
                .evaluateRecommendationChains(true)
                .expectedTools(List.of("get_user_memory", "search_products"))
                .build();
        AgentEvaluationSample sample2 = AgentEvaluationSample.builder()
                .id("s2")
                .userId("u2")
                .queryText("帮我对比 iPad Mini A17 和 iPad Air M3")
                .expectedIntent("recommend_product")
                .expectedRoute("COMPARE_PRODUCT")
                .expectedCategory("tablet")
                .evaluateRecommendationChains(false)
                .build();

        when(intentRecognitionService.recognize(any(IntentRecognitionRequest.class)))
                .thenReturn(IntentRecognitionResponse.builder()
                        .intent("recommend_product")
                        .confidence(0.9)
                        .slots(Map.of("category", "tablet"))
                        .routingHint("recommendation_orchestrator")
                        .strategy("rule")
                        .build());

        when(plannerRouterService.route(any(PlannerRouteRequest.class)))
                .thenReturn(PlannerRouteResponse.builder()
                        .route("BUY_PRODUCT")
                        .recommendation(AgenticRecommendationResponse.builder()
                                .recommendations(List.of(
                                        AgenticRecommendationItem.builder()
                                                .product(Product.builder().productId("P011").category("tablet").price(3499.0).build())
                                                .reason("ok")
                                                .build()
                                ))
                                .build())
                        .build())
                .thenReturn(PlannerRouteResponse.builder()
                        .route("COMPARE_PRODUCT")
                        .build());

        when(agenticRecommendationService.recommend(any()))
                .thenReturn(AgenticRecommendationResponse.builder()
                        .reasoningStyle("tool-calling")
                        .usedTools(List.of("get_user_memory", "search_products"))
                        .recommendations(List.of(
                                AgenticRecommendationItem.builder()
                                        .product(Product.builder().productId("P011").category("tablet").price(3499.0).build())
                                        .reason("ok")
                                        .build()
                        ))
                        .build());
        when(supervisorOrchestrator.recommend(any()))
                .thenReturn(RecommendationResponse.builder()
                        .products(List.of(
                                Product.builder().productId("P011").category("tablet").price(3499.0).build()
                        ))
                        .totalLatencyMs(45.0)
                        .build());

        AgentEvaluationService service = new AgentEvaluationService(
                intentRecognitionService,
                plannerRouterService,
                agenticRecommendationService,
                supervisorOrchestrator,
                new ObjectMapper(),
                List.of(sample1, sample2)
        );

        AgentEvaluationResponse response = service.runBuiltInEvaluation();

        assertThat(response.getSampleCount()).isEqualTo(2);
        assertThat(response.getIntentAccuracy()).isEqualTo(1.0);
        assertThat(response.getPlannerRouteAccuracy()).isEqualTo(1.0);
        assertThat(response.getFixedWorkflowMetrics().getTotalEvaluated()).isEqualTo(1);
        assertThat(response.getAgenticWorkflowMetrics().getToolInvocationSuccessRate()).isEqualTo(1.0);
        assertThat(response.getCaseResults()).hasSize(2);
        assertThat(response.getCaseResults().get(0).isAgenticToolSuccess()).isTrue();
    }

    @Test
    void shouldSupportQuickAndLimitedEvaluationRuns() {
        IntentRecognitionService intentRecognitionService = mock(IntentRecognitionService.class);
        PlannerRouterService plannerRouterService = mock(PlannerRouterService.class);
        AgenticRecommendationService agenticRecommendationService = mock(AgenticRecommendationService.class);
        SupervisorOrchestrator supervisorOrchestrator = mock(SupervisorOrchestrator.class);

        AgentEvaluationSample sample1 = AgentEvaluationSample.builder()
                .id("s1")
                .userId("u1")
                .queryText("q1")
                .expectedIntent("recommend_product")
                .expectedRoute("BUY_PRODUCT")
                .evaluateRecommendationChains(false)
                .build();
        AgentEvaluationSample sample2 = AgentEvaluationSample.builder()
                .id("s2")
                .userId("u2")
                .queryText("q2")
                .expectedIntent("recommend_product")
                .expectedRoute("BUY_PRODUCT")
                .evaluateRecommendationChains(false)
                .build();
        AgentEvaluationSample sample3 = AgentEvaluationSample.builder()
                .id("s3")
                .userId("u3")
                .queryText("q3")
                .expectedIntent("recommend_product")
                .expectedRoute("BUY_PRODUCT")
                .evaluateRecommendationChains(false)
                .build();

        when(intentRecognitionService.recognize(any(IntentRecognitionRequest.class)))
                .thenReturn(IntentRecognitionResponse.builder()
                        .intent("recommend_product")
                        .confidence(0.9)
                        .slots(Map.of())
                        .routingHint("recommendation_orchestrator")
                        .strategy("rule")
                        .build());

        when(plannerRouterService.route(any(PlannerRouteRequest.class)))
                .thenReturn(PlannerRouteResponse.builder().route("BUY_PRODUCT").build());

        AgentEvaluationService service = new AgentEvaluationService(
                intentRecognitionService,
                plannerRouterService,
                agenticRecommendationService,
                supervisorOrchestrator,
                new ObjectMapper(),
                List.of(sample1, sample2, sample3)
        );

        AgentEvaluationResponse limited = service.runBuiltInEvaluation(2, false);
        AgentEvaluationResponse quick = service.runBuiltInEvaluation(null, true);

        assertThat(limited.getSampleCount()).isEqualTo(2);
        assertThat(quick.getSampleCount()).isEqualTo(3);
    }
}
