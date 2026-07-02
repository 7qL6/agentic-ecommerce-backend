package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class RuleBasedKnowledgeReranker implements KnowledgeReranker {

    private final CrossEncoderRerankService crossEncoderRerankService;

    public RuleBasedKnowledgeReranker() {
        this(new CrossEncoderRerankService(true, ""));
    }

    public RuleBasedKnowledgeReranker(CrossEncoderRerankService crossEncoderRerankService) {
        this.crossEncoderRerankService = crossEncoderRerankService;
    }

    @Override
    public List<KnowledgeChunkView> rerank(String query, List<KnowledgeChunkView> candidates, int topK) {
        int resolvedTopK = topK <= 0 ? 3 : Math.min(topK, 5);
        List<String> queryTokens = InMemoryKnowledgeRetriever.tokenize(InMemoryKnowledgeRetriever.normalize(query));
        List<KnowledgeChunkView> baseRanked = candidates.stream()
                .map(chunk -> withRuleScore(chunk, queryTokens))
                .sorted(Comparator.comparingDouble(KnowledgeChunkView::getScore).reversed())
                .toList();
        List<KnowledgeChunkView> sorted = crossEncoderRerankService.rerank(query, baseRanked, Math.max(resolvedTopK * 2, resolvedTopK), queryTokens);
        if (sorted.isEmpty()) {
            sorted = baseRanked;
        }
        return diversify(sorted, resolvedTopK);
    }

    private KnowledgeChunkView withRuleScore(KnowledgeChunkView chunk, List<String> queryTokens) {
        double score = chunk.getScore();
        Set<String> tags = new HashSet<>(chunk.getTags() == null ? List.of() : chunk.getTags());
        for (String token : queryTokens) {
            if (tags.contains(token)) {
                score += 1.5;
            }
            if (chunk.getProductId() != null && token.equalsIgnoreCase(chunk.getProductId())) {
                score += 4.0;
            }
        }
        if ("buying_guide".equals(chunk.getSourceType())) {
            score += 0.4;
        }
        return chunk.toBuilder().score(score).build();
    }

    private List<KnowledgeChunkView> diversify(List<KnowledgeChunkView> sorted, int topK) {
        List<KnowledgeChunkView> selected = new ArrayList<>();
        Set<String> seenProducts = new HashSet<>();
        for (KnowledgeChunkView chunk : sorted) {
            String productKey = chunk.getProductId() == null ? chunk.getChunkId() : chunk.getProductId();
            if (seenProducts.add(productKey)) {
                selected.add(chunk);
            }
            if (selected.size() >= topK) {
                return selected;
            }
        }
        for (KnowledgeChunkView chunk : sorted) {
            if (selected.stream().noneMatch(existing -> existing.getChunkId().equals(chunk.getChunkId()))) {
                selected.add(chunk);
            }
            if (selected.size() >= topK) {
                return selected;
            }
        }
        return selected;
    }
}
