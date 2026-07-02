package com.ecommerce.controller;

import com.ecommerce.common.SecurityContext;
import com.ecommerce.model.AgentExecutionTraceView;
import com.ecommerce.model.AgentEvaluationResponse;
import com.ecommerce.model.AgentToolDescriptor;
import com.ecommerce.model.AgenticRecommendationRequest;
import com.ecommerce.model.AgenticRecommendationResponse;
import com.ecommerce.model.HarnessRunRequest;
import com.ecommerce.model.HarnessRunResponse;
import com.ecommerce.model.HarnessEvaluationRequest;
import com.ecommerce.model.HarnessEvaluationResponse;
import com.ecommerce.model.IntentRecognitionRequest;
import com.ecommerce.model.IntentRecognitionResponse;
import com.ecommerce.model.McpToolCallRequest;
import com.ecommerce.model.MemoryEvaluationRequest;
import com.ecommerce.model.MemoryEvaluationResponse;
import com.ecommerce.model.MemorySearchRequest;
import com.ecommerce.model.MemorySearchResultView;
import com.ecommerce.model.McpServerHealthView;
import com.ecommerce.model.OperationTraceView;
import com.ecommerce.model.PlannerRouteRequest;
import com.ecommerce.model.PlannerRouteResponse;
import com.ecommerce.model.RagQueryRequest;
import com.ecommerce.model.RagQueryResponse;
import com.ecommerce.model.RagEvaluationRequest;
import com.ecommerce.model.RagEvaluationResponse;
import com.ecommerce.model.RagDocumentDeleteResponse;
import com.ecommerce.model.RagDocumentIngestRequest;
import com.ecommerce.model.RagDocumentIngestResponse;
import com.ecommerce.model.RecommendationHistoryResponse;
import com.ecommerce.model.RecommendationRequest;
import com.ecommerce.model.RecommendationResponse;
import com.ecommerce.model.UserFeedbackRequest;
import com.ecommerce.model.UserFeedbackResponse;
import com.ecommerce.model.UserMemoryView;
import com.ecommerce.model.UserTaskMemoryRequest;
import com.ecommerce.model.UserTaskMemoryView;
import com.ecommerce.model.ToolAuditView;
import com.ecommerce.model.ToolAccessContext;
import com.ecommerce.orchestrator.SupervisorOrchestrator;
import com.ecommerce.service.AgenticRecommendationService;
import com.ecommerce.service.AgentEvaluationService;
import com.ecommerce.service.AgentRunHarness;
import com.ecommerce.service.HarnessEvaluationService;
import com.ecommerce.service.UserFeedbackService;
import com.ecommerce.service.IntentRecognitionService;
import com.ecommerce.service.KnowledgeRagService;
import com.ecommerce.service.KnowledgeIngestionService;
import com.ecommerce.service.McpStdioClient;
import com.ecommerce.service.McpToolExecutor;
import com.ecommerce.service.ObservabilityService;
import com.ecommerce.service.OperationTraceService;
import com.ecommerce.service.MemoryEvaluationService;
import com.ecommerce.service.PlannerRouterService;
import com.ecommerce.service.PromptInjectionGuard;
import com.ecommerce.service.RagEvaluationService;
import com.ecommerce.service.RecommendationHistoryService;
import com.ecommerce.service.CompositeAgentToolRegistry;
import com.ecommerce.service.DeploymentReadinessService;
import com.ecommerce.service.ToolAuditService;
import com.ecommerce.service.UserMemoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Tag(name = "Recommendation API", description = "Recommendation generation, health checks, experiments, and history queries.")
@RestController
@RequestMapping("/api/v1")
public class RecommendationController {

    private final SupervisorOrchestrator orchestrator;
    private final RecommendationHistoryService recommendationHistoryService;
    private final IntentRecognitionService intentRecognitionService;
    private final UserMemoryService userMemoryService;
    private final UserFeedbackService userFeedbackService;
    private final AgenticRecommendationService agenticRecommendationService;
    private final AgentEvaluationService agentEvaluationService;
    private final MemoryEvaluationService memoryEvaluationService;
    private final HarnessEvaluationService harnessEvaluationService;
    private final PlannerRouterService plannerRouterService;
    private final KnowledgeRagService knowledgeRagService;
    private final KnowledgeIngestionService knowledgeIngestionService;
    private final RagEvaluationService ragEvaluationService;
    private final CompositeAgentToolRegistry compositeAgentToolRegistry;
    private final AgentRunHarness agentRunHarness;
    private final McpStdioClient mcpStdioClient;
    private final McpToolExecutor mcpToolExecutor;
    private final ToolAuditService toolAuditService;
    private final PromptInjectionGuard promptInjectionGuard;
    private final ObservabilityService observabilityService;
    private final OperationTraceService operationTraceService;
    private final DeploymentReadinessService deploymentReadinessService;

    public RecommendationController(
            SupervisorOrchestrator orchestrator,
            RecommendationHistoryService recommendationHistoryService,
            IntentRecognitionService intentRecognitionService,
            UserMemoryService userMemoryService,
            UserFeedbackService userFeedbackService,
            AgenticRecommendationService agenticRecommendationService,
            AgentEvaluationService agentEvaluationService,
            MemoryEvaluationService memoryEvaluationService,
            HarnessEvaluationService harnessEvaluationService,
            PlannerRouterService plannerRouterService,
            KnowledgeRagService knowledgeRagService,
            KnowledgeIngestionService knowledgeIngestionService,
            RagEvaluationService ragEvaluationService,
            CompositeAgentToolRegistry compositeAgentToolRegistry,
            AgentRunHarness agentRunHarness,
            McpStdioClient mcpStdioClient,
            McpToolExecutor mcpToolExecutor,
            ToolAuditService toolAuditService,
            PromptInjectionGuard promptInjectionGuard,
            ObservabilityService observabilityService,
            OperationTraceService operationTraceService,
            DeploymentReadinessService deploymentReadinessService) {
        this.orchestrator = orchestrator;
        this.recommendationHistoryService = recommendationHistoryService;
        this.intentRecognitionService = intentRecognitionService;
        this.userMemoryService = userMemoryService;
        this.userFeedbackService = userFeedbackService;
        this.agenticRecommendationService = agenticRecommendationService;
        this.agentEvaluationService = agentEvaluationService;
        this.memoryEvaluationService = memoryEvaluationService;
        this.harnessEvaluationService = harnessEvaluationService;
        this.plannerRouterService = plannerRouterService;
        this.knowledgeRagService = knowledgeRagService;
        this.knowledgeIngestionService = knowledgeIngestionService;
        this.ragEvaluationService = ragEvaluationService;
        this.compositeAgentToolRegistry = compositeAgentToolRegistry;
        this.agentRunHarness = agentRunHarness;
        this.mcpStdioClient = mcpStdioClient;
        this.mcpToolExecutor = mcpToolExecutor;
        this.toolAuditService = toolAuditService;
        this.promptInjectionGuard = promptInjectionGuard;
        this.observabilityService = observabilityService;
        this.operationTraceService = operationTraceService;
        this.deploymentReadinessService = deploymentReadinessService;
    }

    @Operation(summary = "Generate recommendations", description = "Runs the multi-agent workflow and returns recommended products with marketing copy.")
    @PostMapping("/recommend")
    public ResponseEntity<RecommendationResponse> recommend(@Valid @RequestBody RecommendationRequest request) {
        promptInjectionGuard.assertSafe(request.getQueryText());
        return ResponseEntity.ok(orchestrator.recommend(request));
    }

    @Operation(summary = "Recognize user intent", description = "Classifies a natural-language request and extracts lightweight slots for routing and recommendation hints.")
    @PostMapping("/intents/recognize")
    public ResponseEntity<IntentRecognitionResponse> recognizeIntent(@Valid @RequestBody IntentRecognitionRequest request) {
        promptInjectionGuard.assertSafe(request.getQueryText());
        return ResponseEntity.ok(intentRecognitionService.recognize(request));
    }

    @Operation(summary = "Submit user feedback", description = "Persists click/like/dislike feedback and updates lightweight user memory for future recommendation requests.")
    @PostMapping("/feedback")
    public ResponseEntity<UserFeedbackResponse> submitFeedback(@Valid @RequestBody UserFeedbackRequest request) {
        return ResponseEntity.ok(userFeedbackService.submit(request));
    }

    @Operation(summary = "Agentic recommendation with tool calling", description = "Lets the LLM decide which tools to call, such as user memory lookup, product search, product knowledge search, and comparison, then returns structured recommendation JSON.")
    @PostMapping("/agentic/recommend")
    public ResponseEntity<AgenticRecommendationResponse> agenticRecommend(@Valid @RequestBody AgenticRecommendationRequest request) {
        promptInjectionGuard.assertSafe(request.getQueryText());
        return ResponseEntity.ok(agenticRecommendationService.recommend(request));
    }

    @Operation(summary = "Planner-based dynamic router", description = "Uses planner-style intent routing to dynamically send the request to recommendation, comparison, discount discovery, product knowledge, or after-sales support workflows.")
    @PostMapping("/planner/route")
    public ResponseEntity<PlannerRouteResponse> plannerRoute(@Valid @RequestBody PlannerRouteRequest request) {
        promptInjectionGuard.assertSafe(request.getQueryText());
        return ResponseEntity.ok(plannerRouterService.route(request));
    }

    @Operation(summary = "Query product knowledge RAG", description = "Retrieves chunked product specs, review summaries, buying guides, and FAQ snippets, then returns a grounded answer plus retrieved context.")
    @PostMapping("/rag/query")
    public ResponseEntity<RagQueryResponse> ragQuery(@Valid @RequestBody RagQueryRequest request) {
        promptInjectionGuard.assertSafe(request.getQueryText());
        return ResponseEntity.ok(knowledgeRagService.query(request));
    }

    @Operation(summary = "Ingest a RAG document", description = "Chunks a document, indexes it into the active knowledge store, and makes it available for RAG retrieval.")
    @PostMapping("/rag/documents")
    public ResponseEntity<RagDocumentIngestResponse> ingestRagDocument(@Valid @RequestBody RagDocumentIngestRequest request) {
        promptInjectionGuard.assertSafe(request.getTitle());
        promptInjectionGuard.assertSafe(request.getContent());
        return ResponseEntity.ok(knowledgeIngestionService.ingest(request));
    }

    @Operation(summary = "Delete an ingested RAG document", description = "Deletes chunks previously ingested for the given sourceId.")
    @DeleteMapping("/rag/documents/{sourceId}")
    public ResponseEntity<RagDocumentDeleteResponse> deleteRagDocument(@PathVariable String sourceId) {
        return ResponseEntity.ok(knowledgeIngestionService.delete(sourceId));
    }

    @Operation(summary = "Evaluate product knowledge RAG", description = "Runs built-in or supplied RAG evaluation cases and reports hit rate, recall@k, and latency.")
    @PostMapping("/rag/evaluate")
    public ResponseEntity<RagEvaluationResponse> evaluateRag(@RequestBody(required = false) RagEvaluationRequest request) {
        if (request != null && request.getCases() != null) {
            request.getCases().stream()
                    .map(testCase -> testCase.getQueryText())
                    .forEach(promptInjectionGuard::assertSafe);
        }
        return ResponseEntity.ok(ragEvaluationService.evaluate(request));
    }

    @Operation(summary = "Run built-in agent evaluation", description = "Executes the built-in evaluation suite and reports intent accuracy, planner route accuracy, budget compliance, category hit rate, tool-calling success rate, JSON parse success rate, average latency, and fallback ratio. Use quick=true for a 5-sample smoke test or limit=N to cap the number of evaluated samples.")
    @PostMapping("/evaluation/agent")
    public ResponseEntity<AgentEvaluationResponse> runAgentEvaluation(
            @RequestParam(required = false) Integer limit,
            @RequestParam(defaultValue = "false") boolean quick) {
        return ResponseEntity.ok(agentEvaluationService.runBuiltInEvaluation(limit, quick));
    }

    @Operation(summary = "Evaluate memory extraction", description = "Runs built-in or supplied memory evaluation cases and reports fact hit rate, recall, and latency.")
    @PostMapping("/memory/evaluate")
    public ResponseEntity<MemoryEvaluationResponse> evaluateMemory(@RequestBody(required = false) MemoryEvaluationRequest request) {
        return ResponseEntity.ok(memoryEvaluationService.evaluate(request));
    }

    @Operation(summary = "Health check", description = "Simple application health endpoint for quick service checks.")
    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "service", "multi-agent-ecommerce",
                "language", "java",
                "docs", "/swagger-ui.html"
        ));
    }

    @Operation(summary = "List experiment configuration", description = "Returns the active experiment groups used by recommendation orchestration.")
    @GetMapping("/experiments")
    public ResponseEntity<Map<String, Object>> experiments() {
        return ResponseEntity.ok(Map.of(
                "rec_strategy", Map.of(
                        "name", "Recommendation strategy experiment",
                        "groups", Map.of(
                                "control", "rule_based",
                                "treatment_llm", "llm_rerank"
                        )
                )
        ));
    }

    @Operation(summary = "Query recommendation history", description = "Looks up a previously generated recommendation response by requestId.")
    @GetMapping("/recommendations/{requestId}")
    public ResponseEntity<RecommendationHistoryResponse> getRecommendationHistory(@PathVariable String requestId) {
        return ResponseEntity.ok(recommendationHistoryService.getByRequestId(requestId));
    }

    @Operation(summary = "Query agent execution traces", description = "Returns per-agent execution traces for a recommendation request, including latency, status, and fallback usage.")
    @GetMapping("/recommendations/{requestId}/traces")
    public ResponseEntity<List<AgentExecutionTraceView>> getRecommendationTraces(@PathVariable String requestId) {
        return ResponseEntity.ok(recommendationHistoryService.getTracesByRequestId(requestId));
    }

    @Operation(summary = "Query user memory", description = "Returns the persisted lightweight preference memory used to influence later recommendation requests.")
    @GetMapping("/users/{userId}/memory")
    public ResponseEntity<UserMemoryView> getUserMemory(@PathVariable String userId) {
        return ResponseEntity.ok(userMemoryService.getByUserId(userId));
    }

    @Operation(summary = "Search user memory", description = "Returns ranked memory facts, events, and tasks using semantic similarity when embeddings are available, plus lexical, importance, and freshness scoring.")
    @PostMapping("/users/{userId}/memory/search")
    public ResponseEntity<List<MemorySearchResultView>> searchUserMemory(
            @PathVariable String userId,
            @RequestBody(required = false) MemorySearchRequest request) {
        String query = request == null ? "" : request.getQuery();
        int limit = request == null || request.getLimit() == null ? 12 : request.getLimit();
        return ResponseEntity.ok(userMemoryService.searchMemory(userId, query, limit));
    }

    @Operation(summary = "Forget user memory", description = "Deletes profile, fact, event, and task memory for a user.")
    @DeleteMapping("/users/{userId}/memory")
    public ResponseEntity<Map<String, Object>> forgetUserMemory(@PathVariable String userId) {
        userMemoryService.forgetUserMemory(userId);
        return ResponseEntity.ok(Map.of("userId", userId, "deleted", true));
    }

    @Operation(summary = "Record user task memory", description = "Persists a task-level memory item for long-running goals, outcomes, and next actions.")
    @PostMapping("/users/{userId}/memory/tasks")
    public ResponseEntity<UserTaskMemoryView> rememberUserTask(
            @PathVariable String userId,
            @RequestBody UserTaskMemoryRequest request) {
        return ResponseEntity.ok(userMemoryService.rememberTask(userId, request));
    }

    @Operation(summary = "List user task memory", description = "Returns recent task-level memory for a user.")
    @GetMapping("/users/{userId}/memory/tasks")
    public ResponseEntity<List<UserTaskMemoryView>> getUserTaskMemory(@PathVariable String userId) {
        return ResponseEntity.ok(userMemoryService.getTaskMemories(userId));
    }

    @Operation(summary = "List available agent tools", description = "Returns local Spring AI tools and configured MCP tool descriptors available to the agent layer.")
    @GetMapping("/agent-tools")
    public ResponseEntity<List<AgentToolDescriptor>> listAgentTools() {
        return ResponseEntity.ok(compositeAgentToolRegistry.listTools());
    }

    @Operation(summary = "List MCP server tools", description = "Local MCP-compatible tool discovery endpoint.")
    @GetMapping("/mcp/tools")
    public ResponseEntity<List<AgentToolDescriptor>> listMcpTools() {
        return ResponseEntity.ok(compositeAgentToolRegistry.listTools().stream()
                .filter(tool -> "mcp".equals(tool.getProvider()))
                .toList());
    }

    @Operation(summary = "Check MCP stdio server health", description = "Returns MCP stdio server availability, schema discovery latency, tool count, and latest discovery error.")
    @GetMapping("/mcp/health")
    public ResponseEntity<List<McpServerHealthView>> mcpHealth() {
        return ResponseEntity.ok(mcpStdioClient.health());
    }

    @Operation(summary = "Call MCP server tool", description = "Local MCP-compatible tool execution endpoint.")
    @PostMapping("/mcp/tools/{toolName}/call")
    public ResponseEntity<Map<String, Object>> callMcpTool(
            @PathVariable String toolName,
            @RequestBody(required = false) McpToolCallRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String subjectId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestHeader(value = "X-Tool-Scopes", required = false) String scopes) {
        Map<String, Object> arguments = request == null || request.getArguments() == null
                ? Map.of()
                : request.getArguments();
        ToolAccessContext context = ToolAccessContext.builder()
                .subjectId(firstNonBlank(request == null ? null : request.getSubjectId(), firstNonBlank(subjectId, SecurityContext.currentSubjectId())))
                .role(firstNonBlank(request == null ? null : request.getRole(), firstNonBlank(role, SecurityContext.currentRole())))
                .tenantId(firstNonBlank(request == null ? null : request.getTenantId(), firstNonBlank(tenantId, SecurityContext.currentTenantId())))
                .scopes(resolveScopes(request, scopes))
                .arguments(arguments)
                .build();
        return ResponseEntity.ok(mcpToolExecutor.execute(toolName, arguments, context));
    }

    @Operation(summary = "List tool audit records", description = "Returns recent MCP/tool security audit events.")
    @GetMapping("/tool-audits")
    public ResponseEntity<List<ToolAuditView>> listToolAudits(@RequestParam(defaultValue = "50") int limit) {
        return ResponseEntity.ok(toolAuditService.recent(limit));
    }

    @Operation(summary = "Observability summary", description = "Returns service version, tool policy, recent tool audit snapshots, and metric endpoint hints.")
    @GetMapping("/observability/summary")
    public ResponseEntity<Map<String, Object>> observabilitySummary() {
        return ResponseEntity.ok(observabilityService.summary());
    }

    @Operation(summary = "Deployment readiness report", description = "Returns production-readiness checks for LLM, RAG, MCP, security, rate limiting, and database migrations.")
    @GetMapping("/observability/readiness")
    public ResponseEntity<Map<String, Object>> deploymentReadiness() {
        return ResponseEntity.ok(deploymentReadinessService.report());
    }

    @Operation(summary = "List operation traces", description = "Returns recent internal operation spans for debugging request, RAG, and MCP latency.")
    @GetMapping("/operation-traces")
    public ResponseEntity<List<OperationTraceView>> listOperationTraces(@RequestParam(defaultValue = "50") int limit) {
        return ResponseEntity.ok(operationTraceService.recent(limit));
    }

    @Operation(summary = "List operation traces by traceId", description = "Returns internal operation spans for a traceId in creation order.")
    @GetMapping("/operation-traces/{traceId}")
    public ResponseEntity<List<OperationTraceView>> getOperationTraces(@PathVariable String traceId) {
        return ResponseEntity.ok(operationTraceService.byTraceId(traceId));
    }

    @Operation(summary = "Run an agent harness task", description = "Runs planner, agentic, or fixed workflow through the harness and records trajectory, payload, and tool traces.")
    @PostMapping("/harness/run")
    public ResponseEntity<HarnessRunResponse> runHarness(@Valid @RequestBody HarnessRunRequest request) {
        promptInjectionGuard.assertSafe(request.getQueryText());
        return ResponseEntity.ok(agentRunHarness.run(request));
    }

    @Operation(summary = "List recent agent harness runs", description = "Returns recent persisted harness runs for debugging, replay, and regression inspection.")
    @GetMapping("/harness/runs")
    public ResponseEntity<List<HarnessRunResponse>> listHarnessRuns(@RequestParam(defaultValue = "50") int limit) {
        return ResponseEntity.ok(agentRunHarness.recent(limit));
    }

    @Operation(summary = "Get an agent harness run", description = "Returns a previous persisted harness run by runId.")
    @GetMapping("/harness/runs/{runId}")
    public ResponseEntity<HarnessRunResponse> getHarnessRun(@PathVariable String runId) {
        return ResponseEntity.ok(agentRunHarness.getRun(runId));
    }

    @Operation(summary = "Replay an agent harness run", description = "Re-runs a previous harness request and links the new run to the original parentRunId.")
    @PostMapping("/harness/replay/{runId}")
    public ResponseEntity<HarnessRunResponse> replayHarnessRun(@PathVariable String runId) {
        return ResponseEntity.ok(agentRunHarness.replay(runId));
    }

    @Operation(summary = "Evaluate agent harness workflows", description = "Runs built-in or supplied harness workflow evaluation cases and reports pass rate and latency.")
    @PostMapping("/harness/evaluate")
    public ResponseEntity<HarnessEvaluationResponse> evaluateHarness(@RequestBody(required = false) HarnessEvaluationRequest request) {
        if (request != null && request.getCases() != null) {
            request.getCases().stream()
                    .map(testCase -> testCase.getQueryText())
                    .forEach(promptInjectionGuard::assertSafe);
        }
        return ResponseEntity.ok(harnessEvaluationService.evaluate(request));
    }

    private String firstNonBlank(String left, String right) {
        if (left != null && !left.isBlank()) {
            return left;
        }
        return right;
    }

    private List<String> resolveScopes(McpToolCallRequest request, String scopesHeader) {
        if (request != null && request.getScopes() != null && !request.getScopes().isEmpty()) {
            return request.getScopes();
        }
        if (scopesHeader == null || scopesHeader.isBlank()) {
            return List.of();
        }
        return Arrays.stream(scopesHeader.split(","))
                .map(String::trim)
                .filter(scope -> !scope.isBlank())
                .toList();
    }
}
