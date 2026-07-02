package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class CrossEncoderRerankService {

    private final boolean enabled;
    private final String endpointUrl;
    private final String mode;
    private final double remoteWeight;
    private final RestClient restClient;

    public CrossEncoderRerankService(
            @Value("${app.rag.cross-encoder.enabled:true}") boolean enabled,
            @Value("${app.rag.cross-encoder.endpoint-url:}") String endpointUrl,
            @Value("${app.rag.cross-encoder.mode:auto}") String mode,
            @Value("${app.rag.cross-encoder.remote-timeout-ms:3000}") long timeoutMs,
            @Value("${app.rag.cross-encoder.remote-weight:1.0}") double remoteWeight) {
        this.enabled = enabled;
        this.endpointUrl = endpointUrl == null ? "" : endpointUrl.trim();
        this.mode = mode == null ? "auto" : mode.trim().toLowerCase();
        this.remoteWeight = Math.max(0.0, remoteWeight);
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(Math.max(500, timeoutMs)));
        requestFactory.setReadTimeout(Duration.ofMillis(Math.max(500, timeoutMs)));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    public CrossEncoderRerankService(boolean enabled, String endpointUrl) {
        this(enabled, endpointUrl, "auto", 3000, 1.0);
    }

    public List<KnowledgeChunkView> rerank(String query, List<KnowledgeChunkView> candidates, int topK, List<String> queryTokens) {
        if (!enabled || candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        if (shouldUseRemote()) {
            Optional<List<KnowledgeChunkView>> remote = rerankRemote(query, candidates, topK);
            if (remote.isPresent()) {
                return remote.get();
            }
            if ("remote".equals(mode)) {
                return List.of();
            }
        }
        return candidates.stream()
                .map(chunk -> chunk.toBuilder().score(chunk.getScore() + scoreLocal(chunk, queryTokens)).build())
                .sorted(Comparator.comparingDouble(KnowledgeChunkView::getScore).reversed())
                .limit(Math.max(1, topK))
                .toList();
    }

    public double score(String query, KnowledgeChunkView chunk, List<String> queryTokens) {
        if (!enabled) {
            return 0.0;
        }
        if (shouldUseRemote()) {
            Optional<Double> remoteScore = scoreRemote(query, chunk);
            if (remoteScore.isPresent()) {
                return remoteScore.get();
            }
            if ("remote".equals(mode)) {
                return 0.0;
            }
        }
        return scoreLocal(chunk, queryTokens);
    }

    @SuppressWarnings("unchecked")
    private Optional<List<KnowledgeChunkView>> rerankRemote(String query, List<KnowledgeChunkView> candidates, int topK) {
        try {
            List<Map<String, Object>> documents = candidates.stream()
                    .map(chunk -> Map.of(
                            "id", chunk.getChunkId(),
                            "text", chunk.getTitle() + "\n" + chunk.getContent(),
                            "metadata", Map.of(
                                    "productId", value(chunk.getProductId()),
                                    "sourceType", value(chunk.getSourceType())
                            )
                    ))
                    .toList();
            Object response = restClient.post()
                    .uri(endpointUrl)
                    .body(Map.of(
                            "query", query,
                            "documents", documents,
                            "topK", Math.max(1, topK)
                    ))
                    .retrieve()
                    .body(Map.class);
            Map<String, Double> scores = parseScores(response);
            if (scores.isEmpty()) {
                return Optional.empty();
            }
            List<KnowledgeChunkView> ranked = new ArrayList<>();
            for (KnowledgeChunkView chunk : candidates) {
                Double score = scores.get(chunk.getChunkId());
                if (score != null) {
                    ranked.add(chunk.toBuilder().score(chunk.getScore() + score * remoteWeight).build());
                }
            }
            ranked.sort(Comparator.comparingDouble(KnowledgeChunkView::getScore).reversed());
            return Optional.of(ranked.stream().limit(Math.max(1, topK)).toList());
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    @SuppressWarnings("unchecked")
    private Optional<Double> scoreRemote(String query, KnowledgeChunkView chunk) {
        try {
            Object response = restClient.post()
                    .uri(endpointUrl)
                    .body(Map.of(
                            "query", query,
                            "document", chunk.getTitle() + "\n" + chunk.getContent(),
                            "metadata", Map.of(
                                    "chunkId", chunk.getChunkId(),
                                    "sourceType", value(chunk.getSourceType())
                            )
                    ))
                    .retrieve()
                    .body(Map.class);
            if (response instanceof Map<?, ?> map && map.get("score") instanceof Number number) {
                return Optional.of(number.doubleValue() * remoteWeight);
            }
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private Map<String, Double> parseScores(Object response) {
        Map<String, Double> scores = new HashMap<>();
        if (!(response instanceof Map<?, ?> map)) {
            return scores;
        }
        Object results = map.get("results");
        if (!(results instanceof List<?> list)) {
            results = map.get("scores");
        }
        if (!(results instanceof List<?> list)) {
            return scores;
        }
        for (Object item : list) {
            if (item instanceof Map<?, ?> scoreMap) {
                String id = firstText(scoreMap, "id", "chunkId", "documentId");
                Object score = firstValue(scoreMap, "score", "relevanceScore", "rerankScore");
                if (!id.isBlank() && score instanceof Number number) {
                    scores.put(id, number.doubleValue());
                }
            }
        }
        return scores;
    }

    private double scoreLocal(KnowledgeChunkView chunk, List<String> queryTokens) {
        String document = (chunk.getTitle() + " " + chunk.getContent() + " " + chunk.getTags()).toLowerCase();
        double score = 0.0;
        for (String token : queryTokens) {
            if (document.contains(token.toLowerCase())) {
                score += 0.8;
            }
        }
        if ("buying_guide".equals(chunk.getSourceType()) || "review_summary".equals(chunk.getSourceType())) {
            score += 0.3;
        }
        return score;
    }

    private boolean shouldUseRemote() {
        return ("auto".equals(mode) || "remote".equals(mode)) && !endpointUrl.isBlank();
    }

    private String value(String value) {
        return value == null ? "" : value;
    }

    private String firstText(Map<?, ?> map, String... keys) {
        Object value = firstValue(map, keys);
        return value == null ? "" : value.toString();
    }

    private Object firstValue(Map<?, ?> map, String... keys) {
        for (String key : keys) {
            if (map.containsKey(key)) {
                return map.get(key);
            }
        }
        return null;
    }
}
