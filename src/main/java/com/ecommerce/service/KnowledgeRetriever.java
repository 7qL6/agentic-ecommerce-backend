package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;

import java.util.List;

public interface KnowledgeRetriever {

    List<KnowledgeChunkView> retrieveCandidates(String query, int candidateLimit);
}
