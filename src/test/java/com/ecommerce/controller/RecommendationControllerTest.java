package com.ecommerce.controller;

import com.ecommerce.common.RequestTracingFilter;
import com.ecommerce.common.RateLimitService;
import com.ecommerce.model.AgentExecutionTraceView;
import com.ecommerce.model.AgentEvaluationMetrics;
import com.ecommerce.model.AgentEvaluationResponse;
import com.ecommerce.model.AgenticRecommendationItem;
import com.ecommerce.model.AgenticRecommendationRequest;
import com.ecommerce.model.AgenticRecommendationResponse;
import com.ecommerce.model.HarnessRunRequest;
import com.ecommerce.model.HarnessRunResponse;
import com.ecommerce.model.HarnessStepView;
import com.ecommerce.model.IntentRecognitionRequest;
import com.ecommerce.model.IntentRecognitionResponse;
import com.ecommerce.model.KnowledgeChunkView;
import com.ecommerce.model.OperationTraceView;
import com.ecommerce.model.PlannerRouteRequest;
import com.ecommerce.model.PlannerRouteResponse;
import com.ecommerce.model.Product;
import com.ecommerce.model.RagQueryRequest;
import com.ecommerce.model.RagQueryResponse;
import com.ecommerce.model.RecommendationHistoryResponse;
import com.ecommerce.model.RecommendationItemView;
import com.ecommerce.model.RecommendationRequest;
import com.ecommerce.model.RecommendationResponse;
import com.ecommerce.model.ToolInvocationView;
import com.ecommerce.model.UserFeedbackRequest;
import com.ecommerce.model.UserFeedbackResponse;
import com.ecommerce.model.UserMemoryView;
import com.ecommerce.orchestrator.SupervisorOrchestrator;
import com.ecommerce.service.AgenticRecommendationService;
import com.ecommerce.service.AgentEvaluationService;
import com.ecommerce.service.AgentRunHarness;
import com.ecommerce.service.CompositeAgentToolRegistry;
import com.ecommerce.service.DeploymentReadinessService;
import com.ecommerce.service.HarnessEvaluationService;
import com.ecommerce.service.IntentRecognitionService;
import com.ecommerce.service.KnowledgeRagService;
import com.ecommerce.service.KnowledgeIngestionService;
import com.ecommerce.service.McpStdioClient;
import com.ecommerce.service.McpToolExecutor;
import com.ecommerce.service.MemoryEvaluationService;
import com.ecommerce.service.ObservabilityService;
import com.ecommerce.service.OperationTraceService;
import com.ecommerce.service.PlannerRouterService;
import com.ecommerce.service.PromptInjectionGuard;
import com.ecommerce.service.RagEvaluationService;
import com.ecommerce.service.RecommendationHistoryService;
import com.ecommerce.service.UserFeedbackService;
import com.ecommerce.service.UserMemoryService;
import com.ecommerce.service.ToolAuditService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@WebMvcTest(RecommendationController.class)
@Import(RequestTracingFilter.class)
class RecommendationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private SupervisorOrchestrator supervisorOrchestrator;

    @MockitoBean
    private RecommendationHistoryService recommendationHistoryService;

    @MockitoBean
    private IntentRecognitionService intentRecognitionService;

    @MockitoBean
    private UserMemoryService userMemoryService;

    @MockitoBean
    private UserFeedbackService userFeedbackService;

    @MockitoBean
    private AgenticRecommendationService agenticRecommendationService;

    @MockitoBean
    private AgentEvaluationService agentEvaluationService;

    @MockitoBean
    private MemoryEvaluationService memoryEvaluationService;

    @MockitoBean
    private HarnessEvaluationService harnessEvaluationService;

    @MockitoBean
    private PlannerRouterService plannerRouterService;

    @MockitoBean
    private KnowledgeRagService knowledgeRagService;

    @MockitoBean
    private KnowledgeIngestionService knowledgeIngestionService;

    @MockitoBean
    private RagEvaluationService ragEvaluationService;

    @MockitoBean
    private CompositeAgentToolRegistry compositeAgentToolRegistry;

    @MockitoBean
    private AgentRunHarness agentRunHarness;

    @MockitoBean
    private McpStdioClient mcpStdioClient;

    @MockitoBean
    private McpToolExecutor mcpToolExecutor;

    @MockitoBean
    private ToolAuditService toolAuditService;

    @MockitoBean
    private PromptInjectionGuard promptInjectionGuard;

    @MockitoBean
    private ObservabilityService observabilityService;

    @MockitoBean
    private OperationTraceService operationTraceService;

    @MockitoBean
    private DeploymentReadinessService deploymentReadinessService;

    @MockitoBean
    private RateLimitService rateLimitService;

    @Test
    void shouldReturnRecommendationResponse() throws Exception {
        RecommendationResponse response = RecommendationResponse.builder()
                .requestId("req-1")
                .userId("user-1")
                .products(List.of())
                .marketingCopies(List.of())
                .experimentGroup("control")
                .guardrailWarnings(List.of("Filtered one product outside budget."))
                .totalLatencyMs(12.3)
                .build();

        when(supervisorOrchestrator.recommend(any(RecommendationRequest.class))).thenReturn(response);

        RecommendationRequest request = RecommendationRequest.builder()
                .userId("user-1")
                .numItems(3)
                .build();

        mockMvc.perform(post("/api/v1/recommend")
                        .header(RequestTracingFilter.REQUEST_ID_HEADER, "trace-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId").value("req-1"))
                .andExpect(header().string(RequestTracingFilter.REQUEST_ID_HEADER, "trace-123"))
                .andExpect(jsonPath("$.experimentGroup").value("control"))
                .andExpect(jsonPath("$.guardrailWarnings[0]").value("Filtered one product outside budget."));
    }

    @Test
    void shouldRejectInvalidPayload() throws Exception {
        RecommendationRequest request = RecommendationRequest.builder()
                .userId("")
                .numItems(0)
                .build();

        mockMvc.perform(post("/api/v1/recommend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists(RequestTracingFilter.REQUEST_ID_HEADER))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void shouldReturnRecommendationHistory() throws Exception {
        RecommendationHistoryResponse historyResponse = RecommendationHistoryResponse.builder()
                .requestId("req-1")
                .userId("user-1")
                .scene("homepage")
                .numItems(1)
                .experimentGroup("control")
                .traces(List.of(
                        AgentExecutionTraceView.builder()
                                .requestId("req-1")
                                .agentName("intent")
                                .stage("intent")
                                .status("SUCCESS")
                                .latencyMs(2.5)
                                .fallbackUsed(false)
                                .build()
                ))
                .items(List.of(
                        RecommendationItemView.builder()
                                .position(1)
                                .marketingCopy("A practical pick for daily use.")
                                .build()
                ))
                .build();

        when(recommendationHistoryService.getByRequestId(eq("req-1"))).thenReturn(historyResponse);

        mockMvc.perform(get("/api/v1/recommendations/req-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId").value("req-1"))
                .andExpect(jsonPath("$.scene").value("homepage"))
                .andExpect(jsonPath("$.traces[0].stage").value("intent"))
                .andExpect(jsonPath("$.traces[0].agentName").value("intent"))
                .andExpect(jsonPath("$.items[0].marketingCopy").value("A practical pick for daily use."));
    }

    @Test
    void shouldReturn404WhenRecommendationHistoryMissing() throws Exception {
        when(recommendationHistoryService.getByRequestId(eq("missing-req")))
                .thenThrow(new com.ecommerce.exception.ResourceNotFoundException("Recommendation record not found for requestId=missing-req"));

        mockMvc.perform(get("/api/v1/recommendations/missing-req"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Recommendation record not found for requestId=missing-req"));
    }

    @Test
    void shouldReturnRecommendationTraces() throws Exception {
        when(recommendationHistoryService.getTracesByRequestId(eq("req-1"))).thenReturn(List.of(
                AgentExecutionTraceView.builder()
                        .requestId("req-1")
                        .agentName("product_rec")
                        .stage("rerank")
                        .status("SUCCESS")
                        .latencyMs(9.4)
                        .fallbackUsed(false)
                        .build()
        ));

        mockMvc.perform(get("/api/v1/recommendations/req-1/traces"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].requestId").value("req-1"))
                .andExpect(jsonPath("$[0].agentName").value("product_rec"))
                .andExpect(jsonPath("$[0].stage").value("rerank"))
                .andExpect(jsonPath("$[0].status").value("SUCCESS"));
    }

    @Test
    void shouldReturnOperationTraces() throws Exception {
        when(operationTraceService.recent(eq(10))).thenReturn(List.of(
                OperationTraceView.builder()
                        .traceId("trace-1")
                        .spanId("span-1")
                        .operationName("rag.query")
                        .component("rag")
                        .status("SUCCESS")
                        .latencyMs(12.5)
                        .attributes(Map.of("topK", 3))
                        .createdAt(Instant.parse("2026-07-01T13:00:00Z"))
                        .build()
        ));

        mockMvc.perform(get("/api/v1/operation-traces?limit=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].traceId").value("trace-1"))
                .andExpect(jsonPath("$[0].operationName").value("rag.query"))
                .andExpect(jsonPath("$[0].component").value("rag"))
                .andExpect(jsonPath("$[0].attributes.topK").value(3));
    }

    @Test
    void shouldReturnOperationTracesByTraceId() throws Exception {
        when(operationTraceService.byTraceId(eq("trace-1"))).thenReturn(List.of(
                OperationTraceView.builder()
                        .traceId("trace-1")
                        .spanId("span-2")
                        .parentSpanId("span-1")
                        .operationName("mcp.tool.execute")
                        .component("mcp")
                        .status("ERROR")
                        .latencyMs(8.2)
                        .errorMessage("denied")
                        .attributes(Map.of("toolName", "mcp_order_lookup"))
                        .createdAt(Instant.parse("2026-07-01T13:00:01Z"))
                        .build()
        ));

        mockMvc.perform(get("/api/v1/operation-traces/trace-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].traceId").value("trace-1"))
                .andExpect(jsonPath("$[0].parentSpanId").value("span-1"))
                .andExpect(jsonPath("$[0].operationName").value("mcp.tool.execute"))
                .andExpect(jsonPath("$[0].status").value("ERROR"))
                .andExpect(jsonPath("$[0].errorMessage").value("denied"));
    }

    @Test
    void shouldReturnDeploymentReadinessReport() throws Exception {
        when(deploymentReadinessService.report()).thenReturn(Map.of(
                "status", "WARN",
                "readyChecks", 4,
                "totalChecks", 8,
                "checks", List.of(
                        Map.of("name", "llm", "status", "WARN", "message", "LLM is running in mock mode."),
                        Map.of("name", "flyway", "status", "READY", "message", "Flyway current migration is 10.")
                ),
                "recommendation", "Project can run, but some production hardening switches are still relaxed."
        ));

        mockMvc.perform(get("/api/v1/observability/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WARN"))
                .andExpect(jsonPath("$.readyChecks").value(4))
                .andExpect(jsonPath("$.checks[0].name").value("llm"))
                .andExpect(jsonPath("$.checks[1].status").value("READY"));
    }

    @Test
    void shouldRecognizeIntent() throws Exception {
        IntentRecognitionResponse response = IntentRecognitionResponse.builder()
                .intent("recommend_product")
                .confidence(0.95)
                .slots(Map.of(
                        "category", "tablet",
                        "numItems", 3,
                        "pricePreference", "budget"
                ))
                .routingHint("recommendation_orchestrator")
                .strategy("rule")
                .build();

        when(intentRecognitionService.recognize(any(IntentRecognitionRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/intents/recognize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "queryText": "推荐3个便宜点的平板"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent").value("recommend_product"))
                .andExpect(jsonPath("$.slots.category").value("tablet"))
                .andExpect(jsonPath("$.slots.numItems").value(3))
                .andExpect(jsonPath("$.routingHint").value("recommendation_orchestrator"))
                .andExpect(jsonPath("$.strategy").value("rule"));
    }

    @Test
    void shouldReturnUserMemory() throws Exception {
        when(userMemoryService.getByUserId(eq("user-1"))).thenReturn(UserMemoryView.builder()
                .userId("user-1")
                .preferredCategory("tablet")
                .priceMin(0.0)
                .priceMax(4000.0)
                .lastIntent("recommend_product")
                .build());

        mockMvc.perform(get("/api/v1/users/user-1/memory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("user-1"))
                .andExpect(jsonPath("$.preferredCategory").value("tablet"))
                .andExpect(jsonPath("$.lastIntent").value("recommend_product"));
    }

    @Test
    void shouldReturnEmptyUserMemoryForNewUser() throws Exception {
        when(userMemoryService.getByUserId(eq("new-user"))).thenReturn(UserMemoryView.builder()
                .userId("new-user")
                .build());

        mockMvc.perform(get("/api/v1/users/new-user/memory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("new-user"))
                .andExpect(jsonPath("$.preferredCategory").doesNotExist())
                .andExpect(jsonPath("$.lastIntent").doesNotExist());
    }

    @Test
    void shouldSubmitUserFeedback() throws Exception {
        when(userFeedbackService.submit(any(UserFeedbackRequest.class))).thenReturn(UserFeedbackResponse.builder()
                .userId("user-1")
                .requestId("req-1")
                .productId("P011")
                .feedbackType("like")
                .updatedMemory(UserMemoryView.builder()
                        .userId("user-1")
                        .preferredCategory("tablet")
                        .lastIntent("feedback_like")
                        .build())
                .build());

        mockMvc.perform(post("/api/v1/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "user-1",
                                  "requestId": "req-1",
                                  "productId": "P011",
                                  "feedbackType": "like"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("user-1"))
                .andExpect(jsonPath("$.feedbackType").value("like"))
                .andExpect(jsonPath("$.updatedMemory.preferredCategory").value("tablet"))
                .andExpect(jsonPath("$.updatedMemory.lastIntent").value("feedback_like"));
    }

    @Test
    void shouldReturnAgenticRecommendationResponse() throws Exception {
        when(agenticRecommendationService.recommend(any(AgenticRecommendationRequest.class)))
                .thenReturn(AgenticRecommendationResponse.builder()
                        .userId("user-1")
                        .queryText("我想买一台适合记笔记的平板，预算4000左右")
                        .intent("product_recommend")
                        .reasoningStyle("tool-calling")
                        .usedTools(List.of("get_user_memory", "search_products", "search_product_knowledge"))
                        .toolTraces(List.of(
                                ToolInvocationView.builder()
                                        .sequence(1)
                                        .toolName("get_user_memory")
                                        .status("SUCCESS")
                                        .inputSummary("userId=user-1")
                                        .outputSummary("memory[userId=user-1, preferredCategory=tablet]")
                                        .latencyMs(3.2)
                                        .build()
                        ))
                        .memorySnapshot(UserMemoryView.builder()
                                .userId("user-1")
                                .preferredCategory("tablet")
                                .build())
                        .recommendations(List.of(
                                AgenticRecommendationItem.builder()
                                        .product(Product.builder().productId("P011").name("iPad Mini A17").category("tablet").price(3499).build())
                                        .reason("Portable note-taking tablet within budget.")
                                        .build()
                        ))
                        .build());

        mockMvc.perform(post("/api/v1/agentic/recommend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "user-1",
                                  "queryText": "我想买一台适合记笔记的平板，预算4000左右"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent").value("product_recommend"))
                .andExpect(jsonPath("$.usedTools[0]").value("get_user_memory"))
                .andExpect(jsonPath("$.toolTraces[0].toolName").value("get_user_memory"))
                .andExpect(jsonPath("$.toolTraces[0].status").value("SUCCESS"))
                .andExpect(jsonPath("$.recommendations[0].product.productId").value("P011"));
    }

    @Test
    void shouldReturnPlannerRouteResponse() throws Exception {
        when(plannerRouterService.route(any(PlannerRouteRequest.class)))
                .thenReturn(PlannerRouteResponse.builder()
                        .userId("user-1")
                        .queryText("帮我对比 iPad Mini A17 和 iPad Air M3")
                        .route("COMPARE_PRODUCT")
                        .plannerIntent("recommend_product")
                        .plannerReason("Planner detected explicit comparison language and routed the request into the product comparison workflow.")
                        .strategy("rule")
                        .comparedProducts(List.of(
                                Product.builder().productId("P011").name("iPad Mini A17").category("tablet").price(3499).build(),
                                Product.builder().productId("P005").name("iPad Air M3").category("tablet").price(4799).build()
                        ))
                        .comparisonSummary("iPad Mini A17 at 3499 RMB | iPad Air M3 at 4799 RMB")
                        .build());

        mockMvc.perform(post("/api/v1/planner/route")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "user-1",
                                  "queryText": "帮我对比 iPad Mini A17 和 iPad Air M3"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.route").value("COMPARE_PRODUCT"))
                .andExpect(jsonPath("$.comparedProducts[0].productId").value("P011"))
                .andExpect(jsonPath("$.comparisonSummary").exists());
    }

    @Test
    void shouldReturnRagQueryResponse() throws Exception {
        when(knowledgeRagService.query(any(RagQueryRequest.class)))
                .thenReturn(RagQueryResponse.builder()
                        .queryText("平板买8GB还是12GB内存")
                        .answer("Based on the retrieved knowledge, 8GB is usually enough for study and notes, while 12GB is better for heavier multitasking.")
                        .retrievedChunks(List.of(
                                KnowledgeChunkView.builder()
                                        .chunkId("guide-memory")
                                        .sourceType("buying_guide")
                                        .title("Tablet memory buying guide")
                                        .content("For note-taking and mainstream study scenarios, 8GB memory is usually enough.")
                                        .score(18.5)
                                        .build()
                        ))
                        .build());

        mockMvc.perform(post("/api/v1/rag/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "queryText": "平板买8GB还是12GB内存",
                                  "topK": 3
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queryText").value("平板买8GB还是12GB内存"))
                .andExpect(jsonPath("$.retrievedChunks[0].chunkId").value("guide-memory"))
                .andExpect(jsonPath("$.answer").exists());
    }

    @Test
    void shouldRunAgentEvaluationWithQuickLimitOptions() throws Exception {
        when(agentEvaluationService.runBuiltInEvaluation(eq(5), eq(true)))
                .thenReturn(AgentEvaluationResponse.builder()
                        .sampleCount(5)
                        .intentAccuracy(0.8)
                        .plannerRouteAccuracy(0.8)
                        .fixedWorkflowMetrics(AgentEvaluationMetrics.builder().totalEvaluated(3).build())
                        .agenticWorkflowMetrics(AgentEvaluationMetrics.builder().totalEvaluated(3).build())
                        .build());

        mockMvc.perform(post("/api/v1/evaluation/agent?limit=5&quick=true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sampleCount").value(5))
                .andExpect(jsonPath("$.intentAccuracy").value(0.8));
    }

    @Test
    void shouldRunHarnessTask() throws Exception {
        when(agentRunHarness.run(any(HarnessRunRequest.class)))
                .thenReturn(HarnessRunResponse.builder()
                        .runId("run-1")
                        .workflow("planner")
                        .userId("user-1")
                        .queryText("recommend a tablet")
                        .status("SUCCESS")
                        .latencyMs(12.0)
                        .responsePayload(Map.of("route", "BUY_PRODUCT"))
                        .trajectory(List.of(HarnessStepView.builder()
                                .sequence(1)
                                .stepName("planner.route")
                                .status("SUCCESS")
                                .latencyMs(10.0)
                                .summary("route=BUY_PRODUCT")
                                .build()))
                        .toolTraces(List.of())
                        .build());

        mockMvc.perform(post("/api/v1/harness/run")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "user-1",
                                  "queryText": "recommend a tablet",
                                  "workflow": "planner"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runId").value("run-1"))
                .andExpect(jsonPath("$.trajectory[0].stepName").value("planner.route"));
    }

    @Test
    void shouldRejectInvalidFeedbackPayload() throws Exception {
        mockMvc.perform(post("/api/v1/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "",
                                  "requestId": "",
                                  "productId": "",
                                  "feedbackType": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void shouldReturn404WhenFeedbackRequestIdMissing() throws Exception {
        when(userFeedbackService.submit(any(UserFeedbackRequest.class)))
                .thenThrow(new com.ecommerce.exception.ResourceNotFoundException("Recommendation record not found for requestId=missing-req"));

        mockMvc.perform(post("/api/v1/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "user-1",
                                  "requestId": "missing-req",
                                  "productId": "P011",
                                  "feedbackType": "like"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Recommendation record not found for requestId=missing-req"));
    }

    @Test
    void shouldReturn400WhenFeedbackTypeInvalid() throws Exception {
        when(userFeedbackService.submit(any(UserFeedbackRequest.class)))
                .thenThrow(new IllegalArgumentException("feedbackType must be one of [click, like, dislike]"));

        mockMvc.perform(post("/api/v1/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "user-1",
                                  "requestId": "req-1",
                                  "productId": "P011",
                                  "feedbackType": "star"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("feedbackType must be one of [click, like, dislike]"));
    }
}
