package com.ecommerce.service;

import com.ecommerce.common.TraceContext;
import com.ecommerce.exception.ResourceNotFoundException;
import com.ecommerce.entity.HarnessRunRecord;
import com.ecommerce.model.AgenticRecommendationRequest;
import com.ecommerce.model.AgenticRecommendationResponse;
import com.ecommerce.model.HarnessRunRequest;
import com.ecommerce.model.HarnessRunResponse;
import com.ecommerce.model.HarnessStepView;
import com.ecommerce.model.PlannerRouteRequest;
import com.ecommerce.model.PlannerRouteResponse;
import com.ecommerce.model.RecommendationRequest;
import com.ecommerce.model.RecommendationResponse;
import com.ecommerce.model.ToolInvocationView;
import com.ecommerce.model.UserTaskMemoryRequest;
import com.ecommerce.orchestrator.SupervisorOrchestrator;
import com.ecommerce.repository.HarnessRunRecordRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AgentRunHarness {

    private final PlannerRouterService plannerRouterService;
    private final AgenticRecommendationService agenticRecommendationService;
    private final SupervisorOrchestrator supervisorOrchestrator;
    private final ObjectMapper objectMapper;
    private final HarnessRunRecordRepository harnessRunRecordRepository;
    private final ObservabilityService observabilityService;
    private final UserMemoryService userMemoryService;
    private final Map<String, HarnessRunResponse> runs = new ConcurrentHashMap<>();

    public AgentRunHarness(
            PlannerRouterService plannerRouterService,
            AgenticRecommendationService agenticRecommendationService,
            SupervisorOrchestrator supervisorOrchestrator,
            ObjectMapper objectMapper,
            HarnessRunRecordRepository harnessRunRecordRepository,
            ObservabilityService observabilityService,
            UserMemoryService userMemoryService) {
        this.plannerRouterService = plannerRouterService;
        this.agenticRecommendationService = agenticRecommendationService;
        this.supervisorOrchestrator = supervisorOrchestrator;
        this.objectMapper = objectMapper;
        this.harnessRunRecordRepository = harnessRunRecordRepository;
        this.observabilityService = observabilityService;
        this.userMemoryService = userMemoryService;
    }

    public HarnessRunResponse run(HarnessRunRequest request) {
        return runInternal(request, null);
    }

    public HarnessRunResponse replay(String runId) {
        HarnessRunResponse existing = getRun(runId);
        return runInternal(existing.getRequest(), runId);
    }

    public List<HarnessRunResponse> recent(int limit) {
        int resolvedLimit = limit <= 0 ? 50 : Math.min(limit, 100);
        return harnessRunRecordRepository.findTop100ByOrderByCreatedAtDesc().stream()
                .limit(resolvedLimit)
                .map(this::toView)
                .toList();
    }

    public HarnessRunResponse getRun(String runId) {
        HarnessRunResponse response = runs.get(runId);
        if (response != null) {
            return response;
        }
        return harnessRunRecordRepository.findByRunId(runId)
                .map(record -> {
                    HarnessRunResponse persisted = toView(record);
                    runs.put(runId, persisted);
                    return persisted;
                })
                .orElseThrow(() -> new ResourceNotFoundException("Harness run not found for runId=" + runId));
    }

    private HarnessRunResponse runInternal(HarnessRunRequest request, String parentRunId) {
        String runId = UUID.randomUUID().toString();
        String traceId = TraceContext.currentTraceId();
        long start = System.nanoTime();
        List<HarnessStepView> trajectory = new ArrayList<>();
        try {
            HarnessRunResponse response = switch (normalizeWorkflow(request.getWorkflow())) {
                case "fixed" -> runFixedWorkflow(runId, parentRunId, traceId, request, trajectory, start);
                case "agentic" -> runAgenticWorkflow(runId, parentRunId, traceId, request, trajectory, start);
                default -> runPlannerWorkflow(runId, parentRunId, traceId, request, trajectory, start);
            };
            runs.put(runId, response);
            persist(response);
            rememberHarnessTask(response);
            observabilityService.recordHarnessRun(response.getWorkflow(), response.getStatus(), response.getLatencyMs() == null ? 0.0 : response.getLatencyMs());
            return response;
        } catch (RuntimeException exception) {
            HarnessRunResponse response = HarnessRunResponse.builder()
                    .runId(runId)
                    .parentRunId(parentRunId)
                    .traceId(traceId)
                    .workflow(normalizeWorkflow(request.getWorkflow()))
                    .userId(request.getUserId())
                    .queryText(request.getQueryText())
                    .status("ERROR")
                    .latencyMs(elapsedMs(start))
                    .request(request)
                    .responsePayload(Map.of())
                    .trajectory(trajectory)
                    .toolTraces(List.of())
                    .errorMessage(exception.getMessage())
                    .createdAt(Instant.now())
                    .build();
            runs.put(runId, response);
            persist(response);
            rememberHarnessTask(response);
            observabilityService.recordHarnessRun(response.getWorkflow(), response.getStatus(), response.getLatencyMs() == null ? 0.0 : response.getLatencyMs());
            throw exception;
        }
    }

    private HarnessRunResponse runPlannerWorkflow(
            String runId,
            String parentRunId,
            String traceId,
            HarnessRunRequest request,
            List<HarnessStepView> trajectory,
            long start) {
        long stepStart = System.nanoTime();
        PlannerRouteResponse plannerResponse = plannerRouterService.route(PlannerRouteRequest.builder()
                .userId(request.getUserId())
                .queryText(request.getQueryText())
                .build());
        trajectory.add(step(1, "planner.route", "SUCCESS", stepStart, "route=" + plannerResponse.getRoute(), null));
        List<ToolInvocationView> toolTraces = plannerResponse.getRecommendation() == null
                ? List.of()
                : plannerResponse.getRecommendation().getToolTraces();
        return success(runId, parentRunId, traceId, "planner", request, start, plannerResponse, trajectory, toolTraces);
    }

    private HarnessRunResponse runAgenticWorkflow(
            String runId,
            String parentRunId,
            String traceId,
            HarnessRunRequest request,
            List<HarnessStepView> trajectory,
            long start) {
        long stepStart = System.nanoTime();
        AgenticRecommendationResponse agenticResponse = agenticRecommendationService.recommend(AgenticRecommendationRequest.builder()
                .userId(request.getUserId())
                .queryText(request.getQueryText())
                .build());
        trajectory.add(step(1, "agentic.recommend", "SUCCESS", stepStart,
                "intent=%s tools=%s".formatted(agenticResponse.getIntent(), agenticResponse.getUsedTools()), null));
        return success(runId, parentRunId, traceId, "agentic", request, start, agenticResponse, trajectory, agenticResponse.getToolTraces());
    }

    private HarnessRunResponse runFixedWorkflow(
            String runId,
            String parentRunId,
            String traceId,
            HarnessRunRequest request,
            List<HarnessStepView> trajectory,
            long start) {
        long stepStart = System.nanoTime();
        RecommendationResponse recommendationResponse = supervisorOrchestrator.recommend(RecommendationRequest.builder()
                .userId(request.getUserId())
                .queryText(request.getQueryText())
                .numItems(request.getNumItems() == null ? 3 : request.getNumItems())
                .context(request.getContext())
                .build());
        trajectory.add(step(1, "fixed.recommend", "SUCCESS", stepStart,
                "requestId=%s products=%d".formatted(recommendationResponse.getRequestId(), recommendationResponse.getProducts().size()), null));
        return success(runId, parentRunId, traceId, "fixed", request, start, recommendationResponse, trajectory, List.of());
    }

    private HarnessRunResponse success(
            String runId,
            String parentRunId,
            String traceId,
            String workflow,
            HarnessRunRequest request,
            long start,
            Object response,
            List<HarnessStepView> trajectory,
            List<ToolInvocationView> toolTraces) {
        return HarnessRunResponse.builder()
                .runId(runId)
                .parentRunId(parentRunId)
                .traceId(traceId)
                .workflow(workflow)
                .userId(request.getUserId())
                .queryText(request.getQueryText())
                .status("SUCCESS")
                .latencyMs(elapsedMs(start))
                .request(request)
                .responsePayload(toMap(response))
                .trajectory(trajectory)
                .toolTraces(toolTraces == null ? List.of() : toolTraces)
                .createdAt(Instant.now())
                .build();
    }

    private HarnessStepView step(int sequence, String name, String status, long start, String summary, String errorMessage) {
        return HarnessStepView.builder()
                .sequence(sequence)
                .stepName(name)
                .status(status)
                .latencyMs(elapsedMs(start))
                .summary(summary)
                .errorMessage(errorMessage)
                .build();
    }

    private Map<String, Object> toMap(Object value) {
        return objectMapper.convertValue(value, new TypeReference<>() {
        });
    }

    private void persist(HarnessRunResponse response) {
        HarnessRunRecord record = new HarnessRunRecord();
        record.setRunId(response.getRunId());
        record.setParentRunId(response.getParentRunId());
        record.setTraceId(response.getTraceId());
        record.setWorkflow(response.getWorkflow());
        record.setUserId(response.getUserId());
        record.setQueryText(response.getQueryText());
        record.setStatus(response.getStatus());
        record.setLatencyMs(response.getLatencyMs() == null ? 0.0 : response.getLatencyMs());
        record.setRequestJson(writeJson(response.getRequest()));
        record.setResponsePayloadJson(writeJson(response.getResponsePayload() == null ? Map.of() : response.getResponsePayload()));
        record.setTrajectoryJson(writeJson(response.getTrajectory() == null ? List.of() : response.getTrajectory()));
        record.setToolTracesJson(writeJson(response.getToolTraces() == null ? List.of() : response.getToolTraces()));
        record.setErrorMessage(response.getErrorMessage());
        record.setCreatedAt(response.getCreatedAt() == null ? Instant.now() : response.getCreatedAt());
        harnessRunRecordRepository.save(record);
    }

    private HarnessRunResponse toView(HarnessRunRecord record) {
        return HarnessRunResponse.builder()
                .runId(record.getRunId())
                .parentRunId(record.getParentRunId())
                .traceId(record.getTraceId())
                .workflow(record.getWorkflow())
                .userId(record.getUserId())
                .queryText(record.getQueryText())
                .status(record.getStatus())
                .latencyMs(record.getLatencyMs())
                .request(readJson(record.getRequestJson(), HarnessRunRequest.class))
                .responsePayload(readJson(record.getResponsePayloadJson(), new TypeReference<Map<String, Object>>() {
                }))
                .trajectory(readJson(record.getTrajectoryJson(), new TypeReference<List<HarnessStepView>>() {
                }))
                .toolTraces(readJson(record.getToolTracesJson(), new TypeReference<List<ToolInvocationView>>() {
                }))
                .errorMessage(record.getErrorMessage())
                .createdAt(record.getCreatedAt())
                .build();
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize harness run", exception);
        }
    }

    private <T> T readJson(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to deserialize harness run", exception);
        }
    }

    private <T> T readJson(String json, TypeReference<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to deserialize harness run", exception);
        }
    }

    private String normalizeWorkflow(String workflow) {
        if (workflow == null || workflow.isBlank()) {
            return "planner";
        }
        return workflow.trim().toLowerCase(Locale.ROOT);
    }

    private double elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000.0;
    }

    private void rememberHarnessTask(HarnessRunResponse response) {
        userMemoryService.rememberTask(response.getUserId(), UserTaskMemoryRequest.builder()
                .traceId(response.getTraceId())
                .goal(response.getQueryText())
                .workflow(response.getWorkflow())
                .status(response.getStatus())
                .outcomeSummary(response.getErrorMessage() == null ? "Harness run completed." : response.getErrorMessage())
                .nextAction("Use harness replay or evaluation if the result needs verification.")
                .importance("ERROR".equals(response.getStatus()) ? 0.9 : 0.65)
                .build());
    }
}
