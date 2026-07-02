package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;

import java.util.List;

public interface KnowledgeReranker {

    List<KnowledgeChunkView> rerank(String query, List<KnowledgeChunkView> candidates, int topK);
}
