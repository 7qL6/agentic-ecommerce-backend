package com.ecommerce.service;

import com.ecommerce.agent.IntentAgent;
import com.ecommerce.model.AgentResult;
import com.ecommerce.model.IntentRecognitionRequest;
import com.ecommerce.model.IntentRecognitionResponse;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class IntentRecognitionService {

    private final IntentAgent intentAgent;

    public IntentRecognitionService(IntentAgent intentAgent) {
        this.intentAgent = intentAgent;
    }

    public IntentRecognitionResponse recognize(IntentRecognitionRequest request) {
        AgentResult result = intentAgent.runAsync(Map.of(
                "queryText", request.getQueryText(),
                "scene", request.getScene(),
                "context", request.getContext() == null ? Map.of() : request.getContext()
        )).join();

        @SuppressWarnings("unchecked")
        Map<String, Object> slots = result.getData() == null
                ? Map.of()
                : (Map<String, Object>) result.getData().getOrDefault("slots", Map.of());

        return IntentRecognitionResponse.builder()
                .intent(result.getData() != null ? String.valueOf(result.getData().getOrDefault("intent", "recommend_product")) : "recommend_product")
                .confidence(result.getConfidence())
                .slots(slots)
                .routingHint(result.getData() != null ? String.valueOf(result.getData().getOrDefault("routing_hint", "recommendation_orchestrator")) : "recommendation_orchestrator")
                .strategy(result.getData() != null ? String.valueOf(result.getData().getOrDefault("strategy", "rule")) : "rule")
                .errorDetail(result.getData() != null ? String.valueOf(result.getData().getOrDefault("error_detail", "")) : "")
                .build();
    }
}
