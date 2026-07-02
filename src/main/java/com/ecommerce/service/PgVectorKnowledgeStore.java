package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

@Service
@ConditionalOnProperty(name = "app.rag.vector-store.provider", havingValue = "pgvector")
public class PgVectorKnowledgeStore implements VectorKnowledgeStore {

    private static final Logger log = LoggerFactory.getLogger(PgVectorKnowledgeStore.class);

    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;
    private final KnowledgeEmbeddingProvider embeddingProvider;
    private final RagKnowledgeCorpus ragKnowledgeCorpus;
    private final ObjectMapper objectMapper;
    private final int dimensions;
    private volatile boolean ready;

    public PgVectorKnowledgeStore(
            JdbcTemplate jdbcTemplate,
            DataSource dataSource,
            KnowledgeEmbeddingProvider embeddingProvider,
            RagKnowledgeCorpus ragKnowledgeCorpus,
            ObjectMapper objectMapper,
            @Value("${app.rag.embedding.dimensions:64}") int dimensions) {
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
        this.embeddingProvider = embeddingProvider;
        this.ragKnowledgeCorpus = ragKnowledgeCorpus;
        this.objectMapper = objectMapper;
        this.dimensions = Math.max(16, Math.min(dimensions, 512));
    }

    @PostConstruct
    public void initialize() {
        if (!isPostgres()) {
            throw new IllegalStateException("app.rag.vector-store.provider=pgvector requires a PostgreSQL datasource");
        }
        jdbcTemplate.execute("CREATE EXTENSION IF NOT EXISTS vector");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS rag_knowledge_chunk (
                    chunk_id VARCHAR(128) PRIMARY KEY,
                    source_type VARCHAR(64) NOT NULL,
                    title VARCHAR(512) NOT NULL,
                    product_id VARCHAR(64),
                    content TEXT NOT NULL,
                    tags_json TEXT NOT NULL,
                    embedding vector(%d) NOT NULL,
                    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
                )
                """.formatted(dimensions));
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_rag_knowledge_chunk_source_type ON rag_knowledge_chunk (source_type)");
        seedCorpus();
        ready = true;
        log.info("pgvector knowledge store initialized with {} dimensions", dimensions);
    }

    @Override
    public double similarity(String query, String documentText) {
        double[] left = embeddingProvider.embed(query);
        double[] right = embeddingProvider.embed(documentText);
        if (left.length != right.length) {
            return 0.0;
        }
        double dot = 0.0;
        for (int i = 0; i < left.length; i++) {
            dot += left[i] * right[i];
        }
        return dot;
    }

    @Override
    public List<KnowledgeChunkView> search(String query, int limit) {
        if (!ready) {
            return List.of();
        }
        int resolvedLimit = limit <= 0 ? 8 : Math.min(limit, 50);
        String vector = toVectorLiteral(embeddingProvider.embed(query));
        return jdbcTemplate.query("""
                        SELECT chunk_id, source_type, title, product_id, content, tags_json,
                               1 - (embedding <=> CAST(? AS vector)) AS score
                        FROM rag_knowledge_chunk
                        ORDER BY embedding <=> CAST(? AS vector)
                        LIMIT ?
                        """,
                (rs, rowNum) -> KnowledgeChunkView.builder()
                        .chunkId(rs.getString("chunk_id"))
                        .sourceType(rs.getString("source_type"))
                        .title(rs.getString("title"))
                        .productId(rs.getString("product_id"))
                        .content(rs.getString("content"))
                        .tags(readTags(rs.getString("tags_json")))
                        .score(Math.max(0.0, rs.getDouble("score")))
                        .build(),
                vector,
                vector,
                resolvedLimit);
    }

    @Override
    public void upsert(KnowledgeChunkView chunk) {
        if (chunk == null || chunk.getChunkId() == null || chunk.getChunkId().isBlank()) {
            return;
        }
        jdbcTemplate.update("""
                        INSERT INTO rag_knowledge_chunk
                            (chunk_id, source_type, title, product_id, content, tags_json, embedding, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, CAST(? AS vector), now())
                        ON CONFLICT (chunk_id) DO UPDATE SET
                            source_type = EXCLUDED.source_type,
                            title = EXCLUDED.title,
                            product_id = EXCLUDED.product_id,
                            content = EXCLUDED.content,
                            tags_json = EXCLUDED.tags_json,
                            embedding = EXCLUDED.embedding,
                            updated_at = now()
                        """,
                chunk.getChunkId(),
                chunk.getSourceType(),
                chunk.getTitle(),
                chunk.getProductId(),
                chunk.getContent(),
                writeTags(chunk.getTags()),
                toVectorLiteral(embeddingProvider.embed(ragKnowledgeCorpus.searchableText(chunk))));
    }

    @Override
    public int deleteByChunkIdPrefix(String chunkIdPrefix) {
        if (chunkIdPrefix == null || chunkIdPrefix.isBlank()) {
            return 0;
        }
        return jdbcTemplate.update("DELETE FROM rag_knowledge_chunk WHERE chunk_id LIKE ?", chunkIdPrefix + "%");
    }

    @Override
    public boolean persistent() {
        return true;
    }

    private void seedCorpus() {
        for (KnowledgeChunkView chunk : ragKnowledgeCorpus.baseChunks()) {
            jdbcTemplate.update("""
                            INSERT INTO rag_knowledge_chunk
                                (chunk_id, source_type, title, product_id, content, tags_json, embedding, updated_at)
                            VALUES (?, ?, ?, ?, ?, ?, CAST(? AS vector), now())
                            ON CONFLICT (chunk_id) DO UPDATE SET
                                source_type = EXCLUDED.source_type,
                                title = EXCLUDED.title,
                                product_id = EXCLUDED.product_id,
                                content = EXCLUDED.content,
                                tags_json = EXCLUDED.tags_json,
                                embedding = EXCLUDED.embedding,
                                updated_at = now()
                            """,
                    chunk.getChunkId(),
                    chunk.getSourceType(),
                    chunk.getTitle(),
                    chunk.getProductId(),
                    chunk.getContent(),
                    writeTags(chunk.getTags()),
                    toVectorLiteral(embeddingProvider.embed(ragKnowledgeCorpus.searchableText(chunk))));
        }
    }

    private boolean isPostgres() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("postgresql");
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to inspect datasource metadata", exception);
        }
    }

    private String writeTags(List<String> tags) {
        try {
            return objectMapper.writeValueAsString(tags == null ? List.of() : tags);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize RAG tags", exception);
        }
    }

    private List<String> readTags(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to deserialize RAG tags", exception);
        }
    }

    private String toVectorLiteral(double[] vector) {
        StringBuilder builder = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(String.format(Locale.ROOT, "%.8f", vector[i]));
        }
        return builder.append(']').toString();
    }
}
