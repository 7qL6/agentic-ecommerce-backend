package com.ecommerce.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@ConditionalOnProperty(name = "app.rag.embedding.provider", havingValue = "local", matchIfMissing = true)
public class LocalHashKnowledgeEmbeddingProvider implements KnowledgeEmbeddingProvider {

    private static final Set<String> STOP_WORDS = Set.of("the", "a", "an", "and", "or", "for", "with", "to", "is", "are", "of");

    private final int dimensions;

    public LocalHashKnowledgeEmbeddingProvider(@Value("${app.rag.embedding.dimensions:64}") int dimensions) {
        this.dimensions = Math.max(16, Math.min(dimensions, 512));
    }

    @Override
    public double[] embed(String text) {
        double[] vector = new double[dimensions];
        List<String> tokens = InMemoryKnowledgeRetriever.tokenize(InMemoryKnowledgeRetriever.normalize(text));
        for (String token : tokens) {
            String normalized = token.toLowerCase(Locale.ROOT);
            if (!STOP_WORDS.contains(normalized)) {
                int index = Math.floorMod(normalized.hashCode(), dimensions);
                vector[index] += 1.0;
            }
        }
        normalize(vector);
        return vector;
    }

    private void normalize(double[] vector) {
        double sum = 0.0;
        for (double value : vector) {
            sum += value * value;
        }
        double norm = Math.sqrt(sum);
        if (norm == 0.0) {
            return;
        }
        for (int i = 0; i < vector.length; i++) {
            vector[i] = vector[i] / norm;
        }
    }
}
