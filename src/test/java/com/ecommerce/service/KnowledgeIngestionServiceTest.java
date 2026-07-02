package com.ecommerce.service;

import com.ecommerce.model.RagDocumentIngestRequest;
import com.ecommerce.model.RagDocumentIngestResponse;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeIngestionServiceTest {

    @Test
    void shouldIngestSearchAndDeleteDocumentChunks() {
        RagKnowledgeCorpus corpus = new RagKnowledgeCorpus();
        InMemoryVectorKnowledgeStore store = new InMemoryVectorKnowledgeStore(new LocalHashKnowledgeEmbeddingProvider(64));
        KnowledgeIngestionService ingestionService = new KnowledgeIngestionService(corpus, store, 120);
        ProductKnowledgeService productKnowledgeService = new ProductKnowledgeService(
                new InMemoryKnowledgeRetriever(store, "hybrid", 1.0, 6.0, corpus),
                new RuleBasedKnowledgeReranker(new CrossEncoderRerankService(false, "")),
                new ExtractiveRagAnswerSynthesizer());

        RagDocumentIngestResponse response = ingestionService.ingest(RagDocumentIngestRequest.builder()
                .sourceId("Tablet Policy 2026")
                .sourceType("policy")
                .title("Tablet battery replacement policy")
                .content("Battery replacement is available for tablets when diagnostics show capacity below 80 percent within the warranty period.")
                .version("2026.07")
                .trustLevel("internal")
                .tags(List.of("battery", "warranty", "tablet"))
                .build());

        assertThat(response.getSourceId()).isEqualTo("tablet-policy-2026");
        assertThat(response.getChunkCount()).isEqualTo(1);
        assertThat(productKnowledgeService.retrieve("tablet battery replacement warranty", 3))
                .extracting("chunkId")
                .contains("doc-tablet-policy-2026-001");

        assertThat(ingestionService.delete("Tablet Policy 2026").getDeletedChunks()).isEqualTo(1);
        assertThat(productKnowledgeService.retrieve("tablet battery replacement warranty", 3))
                .extracting("chunkId")
                .doesNotContain("doc-tablet-policy-2026-001");
    }
}
