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
public class UserMemoryEventView {
    private String traceId;
    private String eventType;
    private String source;
    private String summary;
    private Double confidence;
    private Instant createdAt;
}
