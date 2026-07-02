package com.ecommerce.service;

import com.ecommerce.model.HarnessEvaluationCaseRequest;
import com.ecommerce.model.HarnessEvaluationCaseResult;
import com.ecommerce.model.HarnessEvaluationRequest;
import com.ecommerce.model.HarnessEvaluationResponse;
import com.ecommerce.model.HarnessRunRequest;
import com.ecommerce.model.HarnessRunResponse;
import com.ecommerce.model.ToolInvocationView;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class HarnessEvaluationService {

    private static final List<HarnessEvaluationCaseRequest> BUILT_IN_CASES = List.of(
            HarnessEvaluationCaseRequest.builder()
                    .workflow("planner")
                    .userId("eval-harness-planner")
                    .queryText("recommend a tablet for student notes")
                    .expectedStatus("SUCCESS")
                    .build(),
            HarnessEvaluationCaseRequest.builder()
                    .workflow("fixed")
                    .userId("eval-harness-fixed")
                    .queryText("recommend three budget tablets")
                    .expectedStatus("SUCCESS")
                    .build()
    );

    private final AgentRunHarness agentRunHarness;
    private final ObservabilityService observabilityService;
    private final ObjectMapper objectMapper;

    public HarnessEvaluationService(
            AgentRunHarness agentRunHarness,
            ObservabilityService observabilityService,
            ObjectMapper objectMapper) {
        this.agentRunHarness = agentRunHarness;
        this.observabilityService = observabilityService;
        this.objectMapper = objectMapper;
    }

    public HarnessEvaluationResponse evaluate(HarnessEvaluationRequest request) {
        List<HarnessEvaluationCaseRequest> cases = request == null || request.getCases() == null || request.getCases().isEmpty()
                ? builtInCases()
                : request.getCases();
        List<HarnessEvaluationCaseResult> results = cases.stream()
                .map(this::evaluateCase)
                .toList();
        double passRate = results.stream().filter(result -> Boolean.TRUE.equals(result.getPassed())).count() / (double) results.size();
        double averageLatency = results.stream().mapToDouble(HarnessEvaluationCaseResult::getLatencyMs).average().orElse(0.0);
        int failedCases = (int) results.stream().filter(result -> !Boolean.TRUE.equals(result.getPassed())).count();
        observabilityService.recordEvaluation("harness", passRate, averageLatency);
        return HarnessEvaluationResponse.builder()
                .totalCases(results.size())
                .passRate(passRate)
                .averageLatencyMs(averageLatency)
                .failedCases(failedCases)
                .cases(results)
                .build();
    }

    private HarnessEvaluationCaseResult evaluateCase(HarnessEvaluationCaseRequest testCase) {
        long start = System.nanoTime();
        String expectedStatus = testCase.getExpectedStatus() == null || testCase.getExpectedStatus().isBlank()
                ? "SUCCESS"
                : testCase.getExpectedStatus();
        try {
            HarnessRunResponse response = agentRunHarness.run(HarnessRunRequest.builder()
                    .workflow(testCase.getWorkflow())
                    .userId(testCase.getUserId())
                    .queryText(testCase.getQueryText())
                    .numItems(3)
                    .build());
            List<String> failedAssertions = failedAssertions(testCase, response, expectedStatus);
            List<String> productIds = extractProductIds(response.getResponsePayload());
            List<String> toolNames = extractToolNames(response.getToolTraces());
            return HarnessEvaluationCaseResult.builder()
                    .workflow(response.getWorkflow())
                    .runId(response.getRunId())
                    .traceId(response.getTraceId())
                    .expectedStatus(expectedStatus)
                    .actualStatus(response.getStatus())
                    .passed(failedAssertions.isEmpty())
                    .latencyMs((System.nanoTime() - start) / 1_000_000.0)
                    .matchedProductIds(productIds)
                    .matchedTools(toolNames)
                    .failedAssertions(failedAssertions)
                    .build();
        } catch (RuntimeException exception) {
            List<String> failedAssertions = "ERROR".equals(expectedStatus)
                    ? List.of()
                    : List.of("expectedStatus=" + expectedStatus + " actualStatus=ERROR");
            return HarnessEvaluationCaseResult.builder()
                    .workflow(testCase.getWorkflow())
                    .expectedStatus(expectedStatus)
                    .actualStatus("ERROR")
                    .passed(failedAssertions.isEmpty())
                    .latencyMs((System.nanoTime() - start) / 1_000_000.0)
                    .matchedProductIds(List.of())
                    .matchedTools(List.of())
                    .failedAssertions(failedAssertions)
                    .errorMessage(exception.getMessage())
                    .build();
        }
    }

    private List<HarnessEvaluationCaseRequest> builtInCases() {
        ClassPathResource resource = new ClassPathResource("eval/harness-golden-cases.json");
        if (!resource.exists()) {
            return BUILT_IN_CASES;
        }
        try {
            List<HarnessEvaluationCaseRequest> cases = objectMapper.readValue(
                    resource.getInputStream(), new TypeReference<>() {
                    });
            return cases == null || cases.isEmpty() ? BUILT_IN_CASES : cases;
        } catch (IOException exception) {
            return BUILT_IN_CASES;
        }
    }

    private List<String> failedAssertions(
            HarnessEvaluationCaseRequest testCase,
            HarnessRunResponse response,
            String expectedStatus) {
        List<String> failures = new ArrayList<>();
        if (!expectedStatus.equals(response.getStatus())) {
            failures.add("expectedStatus=" + expectedStatus + " actualStatus=" + response.getStatus());
        }
        List<String> productIds = extractProductIds(response.getResponsePayload());
        for (String expectedProductId : safeList(testCase.getExpectedProductIds())) {
            if (!productIds.contains(expectedProductId)) {
                failures.add("missingProductId=" + expectedProductId);
            }
        }
        List<String> toolNames = extractToolNames(response.getToolTraces());
        for (String expectedTool : safeList(testCase.getExpectedTools())) {
            if (!toolNames.contains(expectedTool)) {
                failures.add("missingTool=" + expectedTool);
            }
        }
        if (testCase.getMinToolCalls() != null && toolNames.size() < testCase.getMinToolCalls()) {
            failures.add("minToolCalls=" + testCase.getMinToolCalls() + " actual=" + toolNames.size());
        }
        if (testCase.getMaxLatencyMs() != null
                && response.getLatencyMs() != null
                && response.getLatencyMs() > testCase.getMaxLatencyMs()) {
            failures.add("maxLatencyMs=" + testCase.getMaxLatencyMs() + " actual=" + response.getLatencyMs());
        }
        return failures;
    }

    @SuppressWarnings("unchecked")
    private List<String> extractProductIds(Object value) {
        Set<String> productIds = new LinkedHashSet<>();
        collectProductIds(value, productIds);
        return List.copyOf(productIds);
    }

    @SuppressWarnings("unchecked")
    private void collectProductIds(Object value, Set<String> productIds) {
        if (value instanceof Map<?, ?> map) {
            Object productId = map.get("productId");
            if (productId != null && !productId.toString().isBlank()) {
                productIds.add(productId.toString());
            }
            Object id = map.get("id");
            if (id != null && id.toString().startsWith("P")) {
                productIds.add(id.toString());
            }
            for (Object child : map.values()) {
                collectProductIds(child, productIds);
            }
        } else if (value instanceof List<?> list) {
            for (Object child : list) {
                collectProductIds(child, productIds);
            }
        }
    }

    private List<String> extractToolNames(List<ToolInvocationView> toolTraces) {
        return safeList(toolTraces).stream()
                .map(ToolInvocationView::getToolName)
                .filter(name -> name != null && !name.isBlank())
                .distinct()
                .toList();
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }
}
