package com.ecommerce.service;

import com.ecommerce.model.MemoryEvaluationCaseRequest;
import com.ecommerce.model.MemoryEvaluationCaseResult;
import com.ecommerce.model.MemoryEvaluationRequest;
import com.ecommerce.model.MemoryEvaluationResponse;
import com.ecommerce.model.UserMemoryView;
import com.ecommerce.model.UserPreferenceFactView;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class MemoryEvaluationService {

    private static final List<MemoryEvaluationCaseRequest> BUILT_IN_CASES = List.of(
            MemoryEvaluationCaseRequest.builder()
                    .userId("eval-memory-tablet")
                    .feedbackType("like")
                    .productCategory("tablet")
                    .productPrice(3499.0)
                    .expectedFacts(List.of("preference.category=tablet", "preference.price_range=1999-4999"))
                    .build(),
            MemoryEvaluationCaseRequest.builder()
                    .userId("eval-memory-office")
                    .feedbackType("click")
                    .productCategory("office")
                    .productPrice(5999.0)
                    .expectedFacts(List.of("preference.category=office"))
                    .build()
    );

    private final UserMemoryService userMemoryService;
    private final ObservabilityService observabilityService;

    public MemoryEvaluationService(UserMemoryService userMemoryService, ObservabilityService observabilityService) {
        this.userMemoryService = userMemoryService;
        this.observabilityService = observabilityService;
    }

    public MemoryEvaluationResponse evaluate(MemoryEvaluationRequest request) {
        List<MemoryEvaluationCaseRequest> cases = request == null || request.getCases() == null || request.getCases().isEmpty()
                ? BUILT_IN_CASES
                : request.getCases();
        List<MemoryEvaluationCaseResult> results = cases.stream()
                .map(this::evaluateCase)
                .toList();
        double hitRate = results.stream().filter(result -> Boolean.TRUE.equals(result.getHit())).count() / (double) results.size();
        double averageRecall = results.stream().mapToDouble(MemoryEvaluationCaseResult::getRecall).average().orElse(0.0);
        double averageLatency = results.stream().mapToDouble(MemoryEvaluationCaseResult::getLatencyMs).average().orElse(0.0);
        observabilityService.recordEvaluation("memory", averageRecall, averageLatency);
        return MemoryEvaluationResponse.builder()
                .totalCases(results.size())
                .hitRate(hitRate)
                .averageRecall(averageRecall)
                .averageLatencyMs(averageLatency)
                .cases(results)
                .build();
    }

    private MemoryEvaluationCaseResult evaluateCase(MemoryEvaluationCaseRequest testCase) {
        long start = System.nanoTime();
        userMemoryService.applyFeedback(
                testCase.getUserId(),
                testCase.getProductCategory(),
                testCase.getProductPrice(),
                testCase.getFeedbackType());
        UserMemoryView memory = userMemoryService.getByUserId(testCase.getUserId());
        List<String> actualFacts = memory.getPreferenceFacts() == null
                ? List.of()
                : memory.getPreferenceFacts().stream().map(this::formatFact).toList();
        List<String> expectedFacts = testCase.getExpectedFacts() == null ? List.of() : testCase.getExpectedFacts();
        double recall = recall(expectedFacts, actualFacts);
        return MemoryEvaluationCaseResult.builder()
                .userId(testCase.getUserId())
                .expectedFacts(expectedFacts)
                .actualFacts(actualFacts)
                .hit(recall > 0.0)
                .recall(recall)
                .latencyMs((System.nanoTime() - start) / 1_000_000.0)
                .build();
    }

    private String formatFact(UserPreferenceFactView fact) {
        return "%s.%s=%s".formatted(fact.getFactType(), fact.getFactKey(), fact.getFactValue());
    }

    private double recall(List<String> expected, List<String> actual) {
        if (expected.isEmpty()) {
            return 1.0;
        }
        Set<String> actualSet = new HashSet<>(actual);
        long hits = expected.stream().filter(actualSet::contains).count();
        return hits / (double) expected.size();
    }
}
