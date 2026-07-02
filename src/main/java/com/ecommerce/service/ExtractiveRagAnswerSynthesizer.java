package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class ExtractiveRagAnswerSynthesizer implements RagAnswerSynthesizer {

    @Override
    public String synthesize(String query, List<KnowledgeChunkView> rankedChunks) {
        if (rankedChunks == null || rankedChunks.isEmpty()) {
            return "No high-confidence knowledge chunks were retrieved for this question. Try clarifying the product, parameter, or scenario.";
        }
        String evidence = rankedChunks.stream()
                .limit(2)
                .map(chunk -> chunk.getTitle() + ": " + chunk.getContent())
                .collect(Collectors.joining(" "));
        return "Based on the retrieved knowledge and reranked product evidence, " + evidence;
    }
}
