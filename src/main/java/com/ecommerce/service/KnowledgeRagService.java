package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import com.ecommerce.model.RagCitationView;
import com.ecommerce.model.RagQueryRequest;
import com.ecommerce.model.RagQueryResponse;
import com.ecommerce.model.RagRetrievalMetricsView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class KnowledgeRagService {

    private final ProductKnowledgeService productKnowledgeService;
    private final String retrievalMode;
    private final boolean rerankingEnabled;
    private final boolean faithfulnessEnabled;
    private final boolean strictFaithfulness;
    private final double minOverlapRatio;
    private final OperationTraceService operationTraceService;

    public KnowledgeRagService(ProductKnowledgeService productKnowledgeService) {
        this(productKnowledgeService, "hybrid", true, true, false, 0.08, null);
    }

    public KnowledgeRagService(
            ProductKnowledgeService productKnowledgeService,
            @Value("${app.rag.retrieval.mode:hybrid}") String retrievalMode,
            @Value("${app.rag.cross-encoder.enabled:true}") boolean rerankingEnabled,
            @Value("${app.rag.faithfulness.enabled:true}") boolean faithfulnessEnabled,
            @Value("${app.rag.faithfulness.strict:false}") boolean strictFaithfulness,
            @Value("${app.rag.faithfulness.min-overlap-ratio:0.08}") double minOverlapRatio,
            OperationTraceService operationTraceService) {
        this.productKnowledgeService = productKnowledgeService;
        this.retrievalMode = retrievalMode;
        this.rerankingEnabled = rerankingEnabled;
        this.faithfulnessEnabled = faithfulnessEnabled;
        this.strictFaithfulness = strictFaithfulness;
        this.minOverlapRatio = minOverlapRatio;
        this.operationTraceService = operationTraceService;
    }

    public RagQueryResponse query(RagQueryRequest request) {
        if (operationTraceService != null) {
            return operationTraceService.trace("rag.query", "rag", Map.of(
                    "topK", request.getTopK(),
                    "retrievalMode", retrievalMode
            ), () -> queryInternal(request));
        }
        return queryInternal(request);
    }

    private RagQueryResponse queryInternal(RagQueryRequest request) {
        int topK = request.getTopK() <= 0 ? 3 : request.getTopK();
        List<KnowledgeChunkView> chunks = productKnowledgeService.retrieve(request.getQueryText(), topK);
        String answer = productKnowledgeService.answerFromChunks(request.getQueryText(), chunks);
        GuardResult guard = guardAnswer(answer, chunks);
        if (strictFaithfulness && !guard.grounded()) {
            answer = "I do not have enough grounded product knowledge to answer this confidently. Please clarify the product or feature.";
        }
        return RagQueryResponse.builder()
                .queryText(request.getQueryText())
                .answer(answer)
                .grounded(guard.grounded())
                .guardrailWarnings(guard.warnings())
                .retrievedChunks(chunks)
                .citations(toCitations(chunks))
                .metrics(toMetrics(chunks))
                .build();
    }

    private List<RagCitationView> toCitations(List<KnowledgeChunkView> chunks) {
        return chunks.stream()
                .map(chunk -> RagCitationView.builder()
                        .citationId("cite-" + chunk.getChunkId())
                        .chunkId(chunk.getChunkId())
                        .title(chunk.getTitle())
                        .sourceType(chunk.getSourceType())
                        .productId(chunk.getProductId())
                        .build())
                .toList();
    }

    private RagRetrievalMetricsView toMetrics(List<KnowledgeChunkView> chunks) {
        return RagRetrievalMetricsView.builder()
                .retrievalMode(retrievalMode)
                .candidateCount(chunks.size())
                .returnedCount(chunks.size())
                .maxScore(chunks.stream()
                        .map(KnowledgeChunkView::getScore)
                        .max(Comparator.naturalOrder())
                        .orElse(0.0))
                .rerankingEnabled(rerankingEnabled)
                .build();
    }

    private GuardResult guardAnswer(String answer, List<KnowledgeChunkView> chunks) {
        if (!faithfulnessEnabled) {
            return new GuardResult(true, List.of());
        }
        List<String> warnings = new ArrayList<>();
        if (chunks == null || chunks.isEmpty()) {
            warnings.add("rag_no_retrieved_context");
            return new GuardResult(false, warnings);
        }
        Set<String> contextTokens = new HashSet<>();
        for (KnowledgeChunkView chunk : chunks) {
            contextTokens.addAll(tokens(chunk.getTitle()));
            contextTokens.addAll(tokens(chunk.getContent()));
            if (chunk.getTags() != null) {
                contextTokens.addAll(chunk.getTags().stream().map(this::normalizeToken).filter(token -> token.length() > 1).toList());
            }
        }
        List<String> answerTokens = tokens(answer);
        if (answerTokens.isEmpty()) {
            warnings.add("rag_empty_answer");
            return new GuardResult(false, warnings);
        }
        long overlap = answerTokens.stream().filter(contextTokens::contains).count();
        double ratio = overlap / (double) answerTokens.size();
        boolean grounded = ratio >= minOverlapRatio;
        if (!grounded) {
            warnings.add("rag_low_context_overlap:%.3f".formatted(ratio));
        }
        return new GuardResult(grounded, warnings);
    }

    private List<String> tokens(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return List.of(text.toLowerCase(Locale.ROOT).split("[^a-z0-9\\u4e00-\\u9fa5]+")).stream()
                .map(this::normalizeToken)
                .filter(token -> token.length() > 1)
                .distinct()
                .toList();
    }

    private String normalizeToken(String token) {
        return token == null ? "" : token.trim().toLowerCase(Locale.ROOT);
    }

    private record GuardResult(boolean grounded, List<String> warnings) {
    }
}
