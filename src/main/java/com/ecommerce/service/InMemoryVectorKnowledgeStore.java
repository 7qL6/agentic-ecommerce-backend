package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import org.springframework.stereotype.Service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@ConditionalOnMissingBean(VectorKnowledgeStore.class)
public class InMemoryVectorKnowledgeStore implements VectorKnowledgeStore {

    private final KnowledgeEmbeddingProvider embeddingProvider;
    private final Map<String, KnowledgeChunkView> chunks = new ConcurrentHashMap<>();

    public InMemoryVectorKnowledgeStore(KnowledgeEmbeddingProvider embeddingProvider) {
        this.embeddingProvider = embeddingProvider;
    }

    @Override
    public double similarity(String query, String documentText) {
        double[] queryVector = embeddingProvider.embed(query);
        double[] documentVector = embeddingProvider.embed(documentText);
        if (queryVector.length != documentVector.length) {
            return 0.0;
        }
        double dot = 0.0;
        for (int i = 0; i < queryVector.length; i++) {
            dot += queryVector[i] * documentVector[i];
        }
        return dot;
    }

    @Override
    public List<KnowledgeChunkView> search(String query, int limit) {
        int resolvedLimit = limit <= 0 ? 8 : Math.min(limit, 50);
        return chunks.values().stream()
                .map(chunk -> chunk.toBuilder()
                        .score(similarity(query, chunk.getTitle() + " " + chunk.getContent() + " " + String.join(" ", chunk.getTags() == null ? List.of() : chunk.getTags())))
                        .build())
                .sorted(Comparator.comparingDouble(KnowledgeChunkView::getScore).reversed())
                .limit(resolvedLimit)
                .toList();
    }

    @Override
    public void upsert(KnowledgeChunkView chunk) {
        if (chunk != null && chunk.getChunkId() != null && !chunk.getChunkId().isBlank()) {
            chunks.put(chunk.getChunkId(), chunk);
        }
    }

    @Override
    public int deleteByChunkIdPrefix(String chunkIdPrefix) {
        if (chunkIdPrefix == null || chunkIdPrefix.isBlank()) {
            return 0;
        }
        int before = chunks.size();
        chunks.keySet().removeIf(chunkId -> chunkId.startsWith(chunkIdPrefix));
        return before - chunks.size();
    }
}
