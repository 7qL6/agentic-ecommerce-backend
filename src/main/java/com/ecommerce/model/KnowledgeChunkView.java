package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class KnowledgeChunkView {
    private String chunkId;
    private String sourceType;
    private String title;
    private String productId;
    private String content;
    private List<String> tags;
    private double score;
}
