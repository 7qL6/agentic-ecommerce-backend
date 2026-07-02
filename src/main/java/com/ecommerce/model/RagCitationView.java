package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RagCitationView {
    private String citationId;
    private String chunkId;
    private String title;
    private String sourceType;
    private String productId;
}
