package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ProductKnowledgeService {

    private static final int DEFAULT_CANDIDATE_LIMIT = 8;

    private final KnowledgeRetriever knowledgeRetriever;
    private final KnowledgeReranker knowledgeReranker;
    private final RagAnswerSynthesizer ragAnswerSynthesizer;

    public ProductKnowledgeService() {
        this(new InMemoryKnowledgeRetriever(), new RuleBasedKnowledgeReranker(), new ExtractiveRagAnswerSynthesizer());
    }

    public ProductKnowledgeService(
            KnowledgeRetriever knowledgeRetriever,
            KnowledgeReranker knowledgeReranker,
            RagAnswerSynthesizer ragAnswerSynthesizer) {
        this.knowledgeRetriever = knowledgeRetriever;
        this.knowledgeReranker = knowledgeReranker;
        this.ragAnswerSynthesizer = ragAnswerSynthesizer;
    }

    public List<String> search(String query) {
        return retrieve(query, 3).stream()
                .map(this::formatChunk)
                .toList();
    }

    public List<KnowledgeChunkView> retrieve(String query, int topK) {
        List<KnowledgeChunkView> candidates = knowledgeRetriever.retrieveCandidates(query, DEFAULT_CANDIDATE_LIMIT);
        return knowledgeReranker.rerank(query, candidates, topK);
    }

    public String answer(String query, int topK) {
        return ragAnswerSynthesizer.synthesize(query, retrieve(query, topK));
    }

    public String answerFromChunks(String query, List<KnowledgeChunkView> chunks) {
        return ragAnswerSynthesizer.synthesize(query, chunks);
    }

    private String formatChunk(KnowledgeChunkView chunk) {
        return "[%s score=%.2f] %s: %s".formatted(
                chunk.getSourceType(),
                chunk.getScore(),
                chunk.getTitle(),
                chunk.getContent());
    }
}
