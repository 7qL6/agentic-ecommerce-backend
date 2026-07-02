package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RagDocumentIngestResponse {
    private String sourceId;
    private String sourceType;
    private String version;
    private String trustLevel;
    private Integer chunkCount;
    private Integer replacedChunks;
    private Boolean persistent;
    private List<KnowledgeChunkView> chunks;
    private Instant ingestedAt;
}
