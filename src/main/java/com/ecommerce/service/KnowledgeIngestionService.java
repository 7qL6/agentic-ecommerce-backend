package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import com.ecommerce.model.RagDocumentDeleteResponse;
import com.ecommerce.model.RagDocumentIngestRequest;
import com.ecommerce.model.RagDocumentIngestResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class KnowledgeIngestionService {

    private final RagKnowledgeCorpus ragKnowledgeCorpus;
    private final VectorKnowledgeStore vectorKnowledgeStore;
    private final int maxChunkChars;

    public KnowledgeIngestionService(
            RagKnowledgeCorpus ragKnowledgeCorpus,
            VectorKnowledgeStore vectorKnowledgeStore,
            @Value("${app.rag.ingestion.max-chunk-chars:700}") int maxChunkChars) {
        this.ragKnowledgeCorpus = ragKnowledgeCorpus;
        this.vectorKnowledgeStore = vectorKnowledgeStore;
        this.maxChunkChars = Math.max(200, Math.min(maxChunkChars, 2000));
    }

    public RagDocumentIngestResponse ingest(RagDocumentIngestRequest request) {
        String sourceId = normalizeSourceId(request.getSourceId());
        String chunkPrefix = chunkPrefix(sourceId);
        int removedFromCorpus = ragKnowledgeCorpus.deleteByChunkIdPrefix(chunkPrefix);
        int removedFromStore = vectorKnowledgeStore.deleteByChunkIdPrefix(chunkPrefix);
        List<KnowledgeChunkView> chunks = buildChunks(request, sourceId, chunkPrefix);
        ragKnowledgeCorpus.upsertIngested(chunks, chunkPrefix);
        chunks.forEach(vectorKnowledgeStore::upsert);
        return RagDocumentIngestResponse.builder()
                .sourceId(sourceId)
                .sourceType(safe(request.getSourceType(), "document"))
                .version(safe(request.getVersion(), "v1"))
                .trustLevel(safe(request.getTrustLevel(), "internal"))
                .chunkCount(chunks.size())
                .replacedChunks(Math.max(removedFromCorpus, removedFromStore))
                .persistent(vectorKnowledgeStore.persistent())
                .chunks(chunks)
                .ingestedAt(Instant.now())
                .build();
    }

    public RagDocumentDeleteResponse delete(String sourceId) {
        String normalizedSourceId = normalizeSourceId(sourceId);
        String chunkPrefix = chunkPrefix(normalizedSourceId);
        int removedFromCorpus = ragKnowledgeCorpus.deleteByChunkIdPrefix(chunkPrefix);
        int removedFromStore = vectorKnowledgeStore.deleteByChunkIdPrefix(chunkPrefix);
        return RagDocumentDeleteResponse.builder()
                .sourceId(normalizedSourceId)
                .deletedChunks(Math.max(removedFromCorpus, removedFromStore))
                .persistent(vectorKnowledgeStore.persistent())
                .deletedAt(Instant.now())
                .build();
    }

    private List<KnowledgeChunkView> buildChunks(RagDocumentIngestRequest request, String sourceId, String chunkPrefix) {
        List<String> parts = splitIntoChunks(request.getContent());
        List<KnowledgeChunkView> chunks = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            chunks.add(KnowledgeChunkView.builder()
                    .chunkId(chunkPrefix + "%03d".formatted(i + 1))
                    .sourceType(safe(request.getSourceType(), "document"))
                    .title(parts.size() == 1 ? request.getTitle() : request.getTitle() + " #" + (i + 1))
                    .productId(blankToNull(request.getProductId()))
                    .content(parts.get(i))
                    .tags(tags(request, sourceId))
                    .score(0.0)
                    .build());
        }
        return chunks;
    }

    private List<String> splitIntoChunks(String content) {
        String normalized = content == null ? "" : content.replace("\r\n", "\n").trim();
        if (normalized.isBlank()) {
            return List.of();
        }
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String paragraph : normalized.split("\\n\\s*\\n|\\n")) {
            String text = paragraph.trim();
            if (text.isBlank()) {
                continue;
            }
            if (text.length() > maxChunkChars) {
                flush(current, chunks);
                splitLongText(text, chunks);
            } else if (current.length() + text.length() + 1 > maxChunkChars) {
                flush(current, chunks);
                current.append(text);
            } else {
                if (!current.isEmpty()) {
                    current.append('\n');
                }
                current.append(text);
            }
        }
        flush(current, chunks);
        return chunks;
    }

    private void splitLongText(String text, List<String> chunks) {
        for (int start = 0; start < text.length(); start += maxChunkChars) {
            int end = Math.min(text.length(), start + maxChunkChars);
            chunks.add(text.substring(start, end).trim());
        }
    }

    private void flush(StringBuilder current, List<String> chunks) {
        if (!current.isEmpty()) {
            chunks.add(current.toString().trim());
            current.setLength(0);
        }
    }

    private List<String> tags(RagDocumentIngestRequest request, String sourceId) {
        Set<String> tags = new LinkedHashSet<>();
        tags.add("source:" + sourceId);
        tags.add("version:" + safe(request.getVersion(), "v1"));
        tags.add("trust:" + safe(request.getTrustLevel(), "internal"));
        if (request.getTags() != null) {
            request.getTags().stream()
                    .map(String::trim)
                    .filter(tag -> !tag.isBlank())
                    .forEach(tags::add);
        }
        return List.copyOf(tags);
    }

    private String chunkPrefix(String sourceId) {
        return "doc-" + sourceId + "-";
    }

    private String normalizeSourceId(String sourceId) {
        String normalized = sourceId == null ? "" : sourceId.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_-]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.isBlank()) {
            throw new IllegalArgumentException("sourceId must not be blank");
        }
        return normalized;
    }

    private String safe(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
