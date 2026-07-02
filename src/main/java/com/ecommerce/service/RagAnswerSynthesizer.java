package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;

import java.util.List;

public interface RagAnswerSynthesizer {

    String synthesize(String query, List<KnowledgeChunkView> rankedChunks);
}
