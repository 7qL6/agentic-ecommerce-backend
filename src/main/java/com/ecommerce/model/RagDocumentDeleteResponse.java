package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RagDocumentDeleteResponse {
    private String sourceId;
    private Integer deletedChunks;
    private Boolean persistent;
    private Instant deletedAt;
}
