package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class MemorySearchResultView {
    private String memoryType;
    private String key;
    private String value;
    private String source;
    private String traceId;
    private Double confidence;
    private Double importance;
    private Double relevanceScore;
    private Instant updatedAt;
}
