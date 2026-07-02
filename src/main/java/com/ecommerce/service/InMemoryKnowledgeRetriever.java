package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class InMemoryKnowledgeRetriever implements KnowledgeRetriever {

    private static final Pattern SPLIT_PATTERN = Pattern.compile("[^a-z0-9\\u4e00-\\u9fa5]+");

    private static final Map<String, String> TOKEN_ALIASES = Map.ofEntries(
            Map.entry("note", "notes"),
            Map.entry("notes", "notes"),
            Map.entry("taking", "notes"),
            Map.entry("study", "study"),
            Map.entry("office", "office"),
            Map.entry("tablet", "tablet"),
            Map.entry("ipad", "tablet"),
            Map.entry("review", "review"),
            Map.entry("guide", "buying-guide"),
            Map.entry("memory", "memory"),
            Map.entry("ram", "memory"),
            Map.entry("battery", "battery"),
            Map.entry("budget", "budget"),
            Map.entry("return", "return"),
            Map.entry("warranty", "warranty"),
            Map.entry("平板", "tablet"),
            Map.entry("平板电脑", "tablet"),
            Map.entry("内存", "memory"),
            Map.entry("续航", "battery"),
            Map.entry("笔记", "notes"),
            Map.entry("学习", "study"),
            Map.entry("办公", "office"),
            Map.entry("选购", "buying-guide")
    );

    private final VectorKnowledgeStore vectorKnowledgeStore;
    private final String retrievalMode;
    private final double keywordWeight;
    private final double vectorWeight;
    private final RagKnowledgeCorpus ragKnowledgeCorpus;

    public InMemoryKnowledgeRetriever() {
        this(new InMemoryVectorKnowledgeStore(new LocalHashKnowledgeEmbeddingProvider(64)), "hybrid", 1.0, 6.0, new RagKnowledgeCorpus());
    }

    public InMemoryKnowledgeRetriever(
            VectorKnowledgeStore vectorKnowledgeStore,
            @Value("${app.rag.retrieval.mode:hybrid}") String retrievalMode,
            @Value("${app.rag.retrieval.keyword-weight:1.0}") double keywordWeight,
            @Value("${app.rag.retrieval.vector-weight:6.0}") double vectorWeight,
            RagKnowledgeCorpus ragKnowledgeCorpus) {
        this.vectorKnowledgeStore = vectorKnowledgeStore;
        this.retrievalMode = retrievalMode == null ? "hybrid" : retrievalMode;
        this.keywordWeight = Math.max(0.0, keywordWeight);
        this.vectorWeight = Math.max(0.0, vectorWeight);
        this.ragKnowledgeCorpus = ragKnowledgeCorpus;
    }

    @Override
    public List<KnowledgeChunkView> retrieveCandidates(String query, int candidateLimit) {
        String normalized = normalize(query);
        List<String> queryTokens = tokenize(normalized);
        int resolvedLimit = candidateLimit <= 0 ? 8 : Math.min(candidateLimit, 20);

        Map<String, KnowledgeChunkView> merged = new LinkedHashMap<>();
        String mode = retrievalMode.toLowerCase(Locale.ROOT);
        if (!"vector".equals(mode)) {
            ragKnowledgeCorpus.baseChunks().stream()
                    .map(chunk -> chunk.toBuilder().score(keywordScore(chunk, normalized, queryTokens) * keywordWeight).build())
                    .forEach(chunk -> merged.put(chunk.getChunkId(), chunk));
        }
        if (!"keyword".equals(mode)) {
            List<KnowledgeChunkView> vectorMatches = vectorKnowledgeStore.search(normalizedQuery(normalized), resolvedLimit);
            if (vectorMatches.isEmpty()) {
                vectorMatches = ragKnowledgeCorpus.baseChunks().stream()
                        .map(chunk -> chunk.toBuilder()
                                .score(vectorKnowledgeStore.similarity(normalized, ragKnowledgeCorpus.searchableText(chunk)))
                                .build())
                        .toList();
            }
            for (KnowledgeChunkView vectorMatch : vectorMatches) {
                double vectorScore = vectorMatch.getScore() * vectorWeight;
                KnowledgeChunkView existing = merged.get(vectorMatch.getChunkId());
                double combinedScore = "vector".equals(mode)
                        ? vectorScore
                        : (existing == null ? 0.0 : existing.getScore()) + vectorScore;
                merged.put(vectorMatch.getChunkId(), vectorMatch.toBuilder().score(combinedScore).build());
            }
        }

        return merged.values().stream()
                .filter(view -> normalized.isBlank() || view.getScore() > 0)
                .sorted(Comparator.comparingDouble(KnowledgeChunkView::getScore).reversed())
                .limit(resolvedLimit)
                .toList();
    }

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.toLowerCase(Locale.ROOT).trim();
        for (Map.Entry<String, String> alias : TOKEN_ALIASES.entrySet()) {
            normalized = normalized.replace(alias.getKey(), " " + alias.getValue() + " ");
        }
        return normalized;
    }

    static List<String> tokenize(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return SPLIT_PATTERN.splitAsStream(value)
                .filter(token -> !token.isBlank())
                .distinct()
                .toList();
    }

    private String normalizedQuery(String normalized) {
        return normalized == null ? "" : normalized;
    }

    private double keywordScore(KnowledgeChunkView chunk, String normalizedQuery, List<String> queryTokens) {
        String normalizedTitle = normalize(chunk.getTitle());
        String normalizedContent = normalize(chunk.getContent());
        String normalizedTags = String.join(" ", chunk.getTags() == null ? List.of() : chunk.getTags()).toLowerCase(Locale.ROOT);

        double keywordScore = 0.0;
        if (!normalizedQuery.isBlank() && normalizedContent.contains(normalizedQuery)) {
            keywordScore += 12.0;
        }
        if (!normalizedQuery.isBlank() && normalizedTitle.contains(normalizedQuery)) {
            keywordScore += 10.0;
        }
        for (String token : queryTokens) {
            if (!token.isBlank() && normalizedTitle.contains(token)) {
                keywordScore += 3.5;
            }
            if (!token.isBlank() && normalizedContent.contains(token)) {
                keywordScore += 2.5;
            }
            if (!token.isBlank() && normalizedTags.contains(token)) {
                keywordScore += 2.0;
            }
        }
        if (chunk.getProductId() != null && normalizedQuery.contains(normalize(chunk.getProductId()))) {
            keywordScore += 8.0;
        }
        return keywordScore;
    }
}
