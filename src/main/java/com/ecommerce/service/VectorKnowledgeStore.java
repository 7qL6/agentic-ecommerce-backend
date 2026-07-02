package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;

import java.util.List;

public interface VectorKnowledgeStore {

    double similarity(String query, String documentText);

    default List<KnowledgeChunkView> search(String query, int limit) {
        return List.of();
    }

    default void upsert(KnowledgeChunkView chunk) {
    }

    default int deleteByChunkIdPrefix(String chunkIdPrefix) {
        return 0;
    }

    default boolean persistent() {
        return false;
    }
}
