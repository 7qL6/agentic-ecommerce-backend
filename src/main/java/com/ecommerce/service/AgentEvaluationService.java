package com.ecommerce.service;

import com.ecommerce.model.AgentEvaluationCaseResult;
import com.ecommerce.model.AgentEvaluationMetrics;
import com.ecommerce.model.AgentEvaluationResponse;
import com.ecommerce.model.AgentEvaluationSample;
import com.ecommerce.model.AgenticRecommendationRequest;
import com.ecommerce.model.AgenticRecommendationResponse;
import com.ecommerce.model.IntentRecognitionRequest;
import com.ecommerce.model.IntentRecognitionResponse;
import com.ecommerce.model.PlannerRouteRequest;
import com.ecommerce.model.PlannerRouteResponse;
import com.ecommerce.model.Product;
import com.ecommerce.model.RecommendationRequest;
import com.ecommerce.model.RecommendationResponse;
import com.ecommerce.orchestrator.SupervisorOrchestrator;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
public class AgentEvaluationService {

    private static final String SAMPLE_RESOURCE_PATH = "evaluation/agent-eval-samples.json";
    private static final int QUICK_SAMPLE_LIMIT = 5;

    private final IntentRecognitionService intentRecognitionService;
    private final PlannerRouterService plannerRouterService;
    private final AgenticRecommendationService agenticRecommendationService;
    private final SupervisorOrchestrator supervisorOrchestrator;
    private final ObjectMapper objectMapper;
    private final List<AgentEvaluationSample> sampleOverride;

    @Autowired
    public AgentEvaluationService(
            IntentRecognitionService intentRecognitionService,
            PlannerRouterService plannerRouterService,
            AgenticRecommendationService agenticRecommendationService,
            SupervisorOrchestrator supervisorOrchestrator,
            ObjectMapper objectMapper) {
        this(intentRecognitionService, plannerRouterService, agenticRecommendationService, supervisorOrchestrator, objectMapper, null);
    }

    AgentEvaluationService(
            IntentRecognitionService intentRecognitionService,
            PlannerRouterService plannerRouterService,
            AgenticRecommendationService agenticRecommendationService,
            SupervisorOrchestrator supervisorOrchestrator,
            ObjectMapper objectMapper,
            List<AgentEvaluationSample> sampleOverride) {
        this.intentRecognitionService = intentRecognitionService;
        this.plannerRouterService = plannerRouterService;
        this.agenticRecommendationService = agenticRecommendationService;
        this.supervisorOrchestrator = supervisorOrchestrator;
        this.objectMapper = objectMapper;
        this.sampleOverride = sampleOverride;
    }

    public AgentEvaluationResponse runBuiltInEvaluation() {
        return runBuiltInEvaluation(null, false);
    }

    public AgentEvaluationResponse runBuiltInEvaluation(Integer limit, boolean quick) {
        List<AgentEvaluationSample> samples = selectSamples(loadSamples(), limit, quick);
        List<AgentEvaluationCaseResult> caseResults = new ArrayList<>();

        int intentMatched = 0;
        int routeMatched = 0;

        int fixedCount = 0;
        int fixedBudgetOk = 0;
        int fixedCategoryOk = 0;
        double fixedLatencySum = 0.0;

        int agenticCount = 0;
        int agenticBudgetOk = 0;
        int agenticCategoryOk = 0;
        int agenticJsonOk = 0;
        int agenticToolSuccess = 0;
        int agenticFallback = 0;
        double agenticLatencySum = 0.0;

        for (AgentEvaluationSample sample : samples) {
            IntentRecognitionResponse intentResponse = intentRecognitionService.recognize(IntentRecognitionRequest.builder()
                    .queryText(sample.getQueryText())
                    .scene("evaluation")
                    .build());
            boolean currentIntentMatched = Objects.equals(sample.getExpectedIntent(), intentResponse.getIntent());
            if (currentIntentMatched) {
                intentMatched++;
            }

            PlannerRouteResponse routeResponse = plannerRouterService.route(PlannerRouteRequest.builder()
                    .userId(sample.getUserId())
                    .queryText(sample.getQueryText())
                    .build());
            boolean currentRouteMatched = Objects.equals(sample.getExpectedRoute(), routeResponse.getRoute());
            if (currentRouteMatched) {
                routeMatched++;
            }

            boolean fixedBudgetMatched = true;
            boolean fixedCategoryMatched = true;
            double fixedLatencyMs = 0.0;
            boolean agenticJsonMatched = true;
            boolean agenticToolMatched = true;
            boolean currentAgenticBudgetMatched = true;
            boolean currentAgenticCategoryMatched = true;
            double agenticLatencyMs = 0.0;
            boolean fallbackUsed = false;
            String reasoningStyle = "";
            List<String> usedTools = List.of();

            if (sample.isEvaluateRecommendationChains()) {
                fixedCount++;
                long fixedStart = System.nanoTime();
                RecommendationResponse fixedWorkflowResponse = supervisorOrchestrator.recommend(RecommendationRequest.builder()
                        .userId(sample.getUserId())
                        .queryText(sample.getQueryText())
                        .numItems(sample.getNumItems() == null ? 3 : sample.getNumItems())
                        .build());
                fixedLatencyMs = fixedWorkflowResponse.getTotalLatencyMs() > 0
                        ? fixedWorkflowResponse.getTotalLatencyMs()
                        : ((System.nanoTime() - fixedStart) / 1_000_000.0);
                fixedBudgetMatched = productsWithinBudget(fixedWorkflowResponse.getProducts(), sample.getExpectedBudgetMax());
                fixedCategoryMatched = productsMatchCategory(fixedWorkflowResponse.getProducts(), sample.getExpectedCategory());
                if (fixedBudgetMatched) {
                    fixedBudgetOk++;
                }
                if (fixedCategoryMatched) {
                    fixedCategoryOk++;
                }
                fixedLatencySum += fixedLatencyMs;

                agenticCount++;
                long agenticStart = System.nanoTime();
                AgenticRecommendationResponse agenticResponse = agenticRecommendationService.recommend(AgenticRecommendationRequest.builder()
                        .userId(sample.getUserId())
                        .queryText(sample.getQueryText())
                        .build());
                agenticLatencyMs = (System.nanoTime() - agenticStart) / 1_000_000.0;
                reasoningStyle = Objects.toString(agenticResponse.getReasoningStyle(), "");
                usedTools = agenticResponse.getUsedTools() == null ? List.of() : agenticResponse.getUsedTools();
                fallbackUsed = reasoningStyle.toLowerCase(Locale.ROOT).contains("fallback");
                agenticJsonMatched = agenticResponse.getRecommendations() != null;
                agenticToolMatched = !fallbackUsed && usedTools.containsAll(sample.getExpectedTools());
                currentAgenticBudgetMatched = productsWithinBudget(
                        agenticResponse.getRecommendations() == null
                                ? List.of()
                                : agenticResponse.getRecommendations().stream().map(item -> item.getProduct()).toList(),
                        sample.getExpectedBudgetMax()
                );
                currentAgenticCategoryMatched = productsMatchCategory(
                        agenticResponse.getRecommendations() == null
                                ? List.of()
                                : agenticResponse.getRecommendations().stream().map(item -> item.getProduct()).toList(),
                        sample.getExpectedCategory()
                );

                if (agenticJsonMatched) {
                    agenticJsonOk++;
                }
                if (agenticToolMatched) {
                    agenticToolSuccess++;
                }
                if (currentAgenticBudgetMatched) {
                    agenticBudgetOk++;
                }
                if (currentAgenticCategoryMatched) {
                    agenticCategoryOk++;
                }
                if (fallbackUsed) {
                    agenticFallback++;
                }
                agenticLatencySum += agenticLatencyMs;
            }

            caseResults.add(AgentEvaluationCaseResult.builder()
                    .sampleId(sample.getId())
                    .queryText(sample.getQueryText())
                    .expectedIntent(sample.getExpectedIntent())
                    .recognizedIntent(intentResponse.getIntent())
                    .intentMatched(currentIntentMatched)
                    .expectedRoute(sample.getExpectedRoute())
                    .actualRoute(routeResponse.getRoute())
                    .routeMatched(currentRouteMatched)
                    .fixedBudgetOk(fixedBudgetMatched)
                    .fixedCategoryOk(fixedCategoryMatched)
                    .fixedLatencyMs(fixedLatencyMs)
                    .agenticJsonParseOk(agenticJsonMatched)
                    .agenticToolSuccess(agenticToolMatched)
                    .agenticBudgetOk(currentAgenticBudgetMatched)
                    .agenticCategoryOk(currentAgenticCategoryMatched)
                    .agenticLatencyMs(agenticLatencyMs)
                    .agenticFallbackUsed(fallbackUsed)
                    .agenticReasoningStyle(reasoningStyle)
                    .usedTools(usedTools)
                    .build());
        }

        return AgentEvaluationResponse.builder()
                .sampleCount(samples.size())
                .intentAccuracy(rate(intentMatched, samples.size()))
                .plannerRouteAccuracy(rate(routeMatched, samples.size()))
                .fixedWorkflowMetrics(AgentEvaluationMetrics.builder()
                        .totalEvaluated(fixedCount)
                        .successRate(1.0)
                        .budgetComplianceRate(rate(fixedBudgetOk, fixedCount))
                        .preferenceCategoryHitRate(rate(fixedCategoryOk, fixedCount))
                        .jsonParseSuccessRate(1.0)
                        .toolInvocationSuccessRate(0.0)
                        .averageLatencyMs(avg(fixedLatencySum, fixedCount))
                        .fallbackRatio(0.0)
                        .build())
                .agenticWorkflowMetrics(AgentEvaluationMetrics.builder()
                        .totalEvaluated(agenticCount)
                        .successRate(1.0)
                        .budgetComplianceRate(rate(agenticBudgetOk, agenticCount))
                        .preferenceCategoryHitRate(rate(agenticCategoryOk, agenticCount))
                        .jsonParseSuccessRate(rate(agenticJsonOk, agenticCount))
                        .toolInvocationSuccessRate(rate(agenticToolSuccess, agenticCount))
                        .averageLatencyMs(avg(agenticLatencySum, agenticCount))
                        .fallbackRatio(rate(agenticFallback, agenticCount))
                        .build())
                .caseResults(caseResults)
                .build();
    }

    private boolean productsWithinBudget(List<Product> products, Double budgetMax) {
        if (budgetMax == null || products == null || products.isEmpty()) {
            return true;
        }
        return products.stream().allMatch(product -> product.getPrice() <= budgetMax);
    }

    private boolean productsMatchCategory(List<Product> products, String expectedCategory) {
        if (expectedCategory == null || expectedCategory.isBlank() || products == null || products.isEmpty()) {
            return true;
        }
        return products.stream().allMatch(product -> expectedCategory.equalsIgnoreCase(product.getCategory()));
    }

    private double rate(int passed, int total) {
        return total == 0 ? 0.0 : ((double) passed) / total;
    }

    private double avg(double sum, int total) {
        return total == 0 ? 0.0 : sum / total;
    }

    private List<AgentEvaluationSample> selectSamples(List<AgentEvaluationSample> samples, Integer limit, boolean quick) {
        if (limit != null && limit <= 0) {
            throw new IllegalArgumentException("limit must be greater than 0");
        }

        int effectiveLimit = limit != null
                ? limit
                : (quick ? QUICK_SAMPLE_LIMIT : samples.size());

        if (effectiveLimit >= samples.size()) {
            return samples;
        }
        return new ArrayList<>(samples.subList(0, effectiveLimit));
    }

    private List<AgentEvaluationSample> loadSamples() {
        if (sampleOverride != null) {
            return sampleOverride;
        }
        try (InputStream inputStream = new ClassPathResource(SAMPLE_RESOURCE_PATH).getInputStream()) {
            return objectMapper.readValue(inputStream, new TypeReference<>() {
            });
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to load agent evaluation samples from " + SAMPLE_RESOURCE_PATH, exception);
        }
    }
}
