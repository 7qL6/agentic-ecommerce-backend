package com.ecommerce.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProductLookupServiceTest {

    private final ProductCatalogService productCatalogService = new ProductCatalogService();
    private final ProductKnowledgeService productKnowledgeService = new ProductKnowledgeService();

    @Test
    void shouldSupportChineseCategoryAliasForTabletSearch() {
        assertThat(productCatalogService.search("平板", 2000.0, 5000.0, "", 5))
                .isNotEmpty()
                .allMatch(product -> "tablet".equals(product.getCategory()));
    }

    @Test
    void shouldReturnKnowledgeForNoteTakingTabletQuery() {
        assertThat(productKnowledgeService.search("iPad Mini A17 note taking"))
                .isNotEmpty()
                .first()
                .asString()
                .contains("iPad Mini A17");
    }

    @Test
    void shouldRetrieveBuyingGuideChunkForMemoryQuestion() {
        assertThat(productKnowledgeService.retrieve("平板买8GB还是12GB内存", 3))
                .isNotEmpty()
                .first()
                .extracting("chunkId")
                .isEqualTo("guide-memory");
    }
}
