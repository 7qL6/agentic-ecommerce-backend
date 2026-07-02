package com.ecommerce.service;

import com.ecommerce.model.AgenticRecommendationResponse;
import com.ecommerce.model.IntentRecognitionResponse;
import com.ecommerce.model.PlannerRouteRequest;
import com.ecommerce.model.PlannerRouteResponse;
import com.ecommerce.model.UserMemoryView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlannerRouterServiceTest {

    private final IntentRecognitionService intentRecognitionService = mock(IntentRecognitionService.class);
    private final UserMemoryService userMemoryService = mock(UserMemoryService.class);
    private final AgenticRecommendationService agenticRecommendationService = mock(AgenticRecommendationService.class);
    private final ProductCatalogService productCatalogService = new ProductCatalogService();
    private final ProductKnowledgeService productKnowledgeService = new ProductKnowledgeService();
    private final KnowledgeRagService knowledgeRagService = new KnowledgeRagService(productKnowledgeService);

    private PlannerRouterService plannerRouterService;

    @BeforeEach
    void setUp() {
        plannerRouterService = new PlannerRouterService(
                intentRecognitionService,
                userMemoryService,
                agenticRecommendationService,
                productCatalogService,
                knowledgeRagService
        );

        when(intentRecognitionService.recognize(any())).thenReturn(IntentRecognitionResponse.builder()
                .intent("recommend_product")
                .confidence(0.92)
                .slots(Map.of("category", "tablet"))
                .routingHint("recommendation_orchestrator")
                .strategy("rule")
                .build());
        when(userMemoryService.getByUserId("user-1")).thenReturn(UserMemoryView.builder()
                .userId("user-1")
                .preferredCategory("tablet")
                .priceMax(4000.0)
                .build());
    }

    @Test
    void shouldRouteCompareIntentToCompareWorkflow() {
        PlannerRouteResponse response = plannerRouterService.route(PlannerRouteRequest.builder()
                .userId("user-1")
                .queryText("帮我对比 iPad Mini A17 和 iPad Air M3")
                .build());

        assertThat(response.getRoute()).isEqualTo("COMPARE_PRODUCT");
        assertThat(response.getComparedProducts()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(response.getComparisonSummary()).isNotBlank();
    }

    @Test
    void shouldRouteDiscountIntentToDiscountWorkflow() {
        PlannerRouteResponse response = plannerRouterService.route(PlannerRouteRequest.builder()
                .userId("user-1")
                .queryText("想找一个有优惠的平板，预算3000")
                .build());

        assertThat(response.getRoute()).isEqualTo("SEARCH_DISCOUNT");
        assertThat(response.getDiscountProducts()).isNotEmpty();
        assertThat(response.getDiscountSummary()).contains("budget");
    }

    @Test
    void shouldRouteAfterSalesIntentToAfterSalesWorkflow() {
        PlannerRouteResponse response = plannerRouterService.route(PlannerRouteRequest.builder()
                .userId("user-1")
                .queryText("这个商品怎么退货，售后流程是什么")
                .build());

        assertThat(response.getRoute()).isEqualTo("AFTER_SALES");
        assertThat(response.getAfterSalesAnswer()).containsIgnoringCase("after-sales");
        assertThat(response.getAfterSalesSteps()).isNotEmpty();
    }

    @Test
    void shouldRouteKnowledgeIntentToRagKnowledgeWorkflow() {
        PlannerRouteResponse response = plannerRouterService.route(PlannerRouteRequest.builder()
                .userId("user-1")
                .queryText("iPad Mini A17 适合记笔记吗")
                .build());

        assertThat(response.getRoute()).isEqualTo("ASK_PRODUCT_KNOWLEDGE");
        assertThat(response.getKnowledgeAnswer()).contains("retrieved knowledge");
        assertThat(response.getRetrievedKnowledge()).isNotEmpty();
    }

    @Test
    void shouldKeepPurchaseDisplayQueryOnBuyRoute() {
        when(agenticRecommendationService.recommend(any())).thenReturn(AgenticRecommendationResponse.builder()
                .userId("user-1")
                .queryText("鎴戞兂涔颁竴鍙伴€傚悎鍔炲叕鐨勬樉绀哄櫒")
                .intent("product_recommend")
                .reasoningStyle("tool-calling")
                .build());

        PlannerRouteResponse response = plannerRouterService.route(PlannerRouteRequest.builder()
                .userId("user-1")
                .queryText("鎴戞兂涔颁竴鍙伴€傚悎鍔炲叕鐨勬樉绀哄櫒")
                .build());

        assertThat(response.getRoute()).isEqualTo("BUY_PRODUCT");
        assertThat(response.getRecommendation()).isNotNull();
    }

    @Test
    void shouldRouteMemoryChoiceQuestionToKnowledgeWorkflow() {
        PlannerRouteResponse response = plannerRouterService.route(PlannerRouteRequest.builder()
                .userId("user-1")
                .queryText("平板8GB还是12GB内存怎么选")
                .build());

        assertThat(response.getRoute()).isEqualTo("ASK_PRODUCT_KNOWLEDGE");
        assertThat(response.getKnowledgeAnswer()).isNotBlank();
    }

    @Test
    void shouldRouteBuyIntentToAgenticRecommendationWorkflow() {
        when(agenticRecommendationService.recommend(any())).thenReturn(AgenticRecommendationResponse.builder()
                .userId("user-1")
                .queryText("推荐一个适合记笔记的平板")
                .intent("product_recommend")
                .reasoningStyle("tool-calling")
                .build());

        PlannerRouteResponse response = plannerRouterService.route(PlannerRouteRequest.builder()
                .userId("user-1")
                .queryText("推荐一个适合记笔记的平板")
                .build());

        assertThat(response.getRoute()).isEqualTo("BUY_PRODUCT");
        assertThat(response.getRecommendation()).isNotNull();
        assertThat(response.getRecommendation().getReasoningStyle()).isEqualTo("tool-calling");
    }
}
