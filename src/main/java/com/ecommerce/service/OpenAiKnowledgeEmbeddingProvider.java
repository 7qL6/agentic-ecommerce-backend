package com.ecommerce.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Service
@ConditionalOnProperty(name = "app.rag.embedding.provider", havingValue = "openai")
public class OpenAiKnowledgeEmbeddingProvider implements KnowledgeEmbeddingProvider {

    private final RestClient restClient;
    private final String model;
    private final boolean fallbackEnabled;
    private final LocalHashKnowledgeEmbeddingProvider fallbackProvider;

    public OpenAiKnowledgeEmbeddingProvider(
            @Value("${app.rag.embedding.base-url:${spring.ai.openai.base-url:https://api.openai.com/v1}}") String baseUrl,
            @Value("${app.rag.embedding.api-key:${spring.ai.openai.api-key:}}") String apiKey,
            @Value("${app.rag.embedding.model:text-embedding-3-small}") String model,
            @Value("${app.rag.embedding.fallback-enabled:true}") boolean fallbackEnabled,
            @Value("${app.rag.embedding.dimensions:1536}") int dimensions) {
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl == null ? "https://api.openai.com/v1" : baseUrl)
                .defaultHeader("Authorization", "Bearer " + (apiKey == null ? "" : apiKey))
                .build();
        this.model = model;
        this.fallbackEnabled = fallbackEnabled;
        this.fallbackProvider = new LocalHashKnowledgeEmbeddingProvider(dimensions);
    }

    @Override
    @SuppressWarnings("unchecked")
    public double[] embed(String text) {
        try {
            Object response = restClient.post()
                    .uri("/embeddings")
                    .body(Map.of(
                            "model", model,
                            "input", text == null ? "" : text
                    ))
                    .retrieve()
                    .body(Map.class);
            if (response instanceof Map<?, ?> map && map.get("data") instanceof List<?> data && !data.isEmpty()) {
                Object first = data.get(0);
                if (first instanceof Map<?, ?> item && item.get("embedding") instanceof List<?> embedding) {
                    return toVector(embedding);
                }
            }
            throw new IllegalStateException("Embedding response did not contain data[0].embedding");
        } catch (RuntimeException exception) {
            if (fallbackEnabled) {
                return fallbackProvider.embed(text);
            }
            throw exception;
        }
    }

    private double[] toVector(List<?> values) {
        double[] vector = new double[values.size()];
        for (int i = 0; i < values.size(); i++) {
            Object value = values.get(i);
            if (value instanceof Number number) {
                vector[i] = number.doubleValue();
            }
        }
        return vector;
    }
}
