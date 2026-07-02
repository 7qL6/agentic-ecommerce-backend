package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import com.ecommerce.model.RagEvaluationCaseRequest;
import com.ecommerce.model.RagEvaluationCaseResult;
import com.ecommerce.model.RagEvaluationRequest;
import com.ecommerce.model.RagEvaluationResponse;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
public class RagEvaluationService {

    private static final List<RagEvaluationCaseRequest> BUILT_IN_CASES = List.of(
            RagEvaluationCaseRequest.builder()
                    .queryText("tablet for student notes within 4000 RMB")
                    .expectedChunkIds(List.of("guide-education", "guide-budget"))
                    .expectedProductIds(List.of("P011", "P006", "P012"))
                    .topK(3)
                    .build(),
            RagEvaluationCaseRequest.builder()
                    .queryText("iPad Mini A17 note taking review")
                    .expectedChunkIds(List.of("spec-p011", "review-p011"))
                    .expectedProductIds(List.of("P011"))
                    .topK(3)
                    .build(),
            RagEvaluationCaseRequest.builder()
                    .queryText("after sales return warranty tablet")
                    .expectedChunkIds(List.of("after-sales"))
                    .expectedProductIds(List.of())
                    .topK(3)
                    .build()
    );

    private final ProductKnowledgeService productKnowledgeService;
    private final ObservabilityService observabilityService;

    public RagEvaluationService(ProductKnowledgeService productKnowledgeService, ObservabilityService observabilityService) {
        this.productKnowledgeService = productKnowledgeService;
        this.observabilityService = observabilityService;
    }

    public RagEvaluationResponse evaluate(RagEvaluationRequest request) {
        List<RagEvaluationCaseRequest> cases = request == null || request.getCases() == null || request.getCases().isEmpty()
                ? BUILT_IN_CASES
                : request.getCases();
        List<RagEvaluationCaseResult> results = cases.stream()
                .map(this::evaluateCase)
                .toList();
        double hitRate = results.stream().filter(result -> Boolean.TRUE.equals(result.getHit())).count() / (double) results.size();
        double averageRecall = results.stream().mapToDouble(RagEvaluationCaseResult::getRecallAtK).average().orElse(0.0);
        double averageLatency = results.stream().mapToDouble(RagEvaluationCaseResult::getLatencyMs).average().orElse(0.0);
        observabilityService.recordEvaluation("rag", averageRecall, averageLatency);
        return RagEvaluationResponse.builder()
                .totalCases(results.size())
                .hitRate(hitRate)
                .averageRecallAtK(averageRecall)
                .averageLatencyMs(averageLatency)
                .cases(results)
                .build();
    }

    private RagEvaluationCaseResult evaluateCase(RagEvaluationCaseRequest testCase) {
        long start = System.nanoTime();
        int topK = testCase.getTopK() == null || testCase.getTopK() <= 0 ? 3 : testCase.getTopK();
        List<KnowledgeChunkView> chunks = productKnowledgeService.retrieve(testCase.getQueryText(), topK);
        double latencyMs = (System.nanoTime() - start) / 1_000_000.0;
        List<String> retrievedChunkIds = chunks.stream().map(KnowledgeChunkView::getChunkId).toList();
        List<String> retrievedProductIds = chunks.stream()
                .map(KnowledgeChunkView::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        List<String> expectedChunkIds = testCase.getExpectedChunkIds() == null ? List.of() : testCase.getExpectedChunkIds();
        List<String> expectedProductIds = testCase.getExpectedProductIds() == null ? List.of() : testCase.getExpectedProductIds();
        double recall = recall(expectedChunkIds, retrievedChunkIds);
        boolean hit = intersects(expectedChunkIds, retrievedChunkIds) || intersects(expectedProductIds, retrievedProductIds);
        return RagEvaluationCaseResult.builder()
                .queryText(testCase.getQueryText())
                .expectedChunkIds(expectedChunkIds)
                .expectedProductIds(expectedProductIds)
                .retrievedChunkIds(retrievedChunkIds)
                .retrievedProductIds(retrievedProductIds)
                .hit(hit)
                .recallAtK(recall)
                .latencyMs(latencyMs)
                .build();
    }

    private boolean intersects(List<String> expected, List<String> actual) {
        Set<String> actualSet = new HashSet<>(actual);
        return expected.stream().anyMatch(actualSet::contains);
    }

    private double recall(List<String> expected, List<String> actual) {
        if (expected.isEmpty()) {
            return actual.isEmpty() ? 1.0 : 0.0;
        }
        Set<String> actualSet = new HashSet<>(actual);
        long hits = expected.stream().filter(actualSet::contains).count();
        return hits / (double) expected.size();
    }
}
