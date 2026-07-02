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
public class McpServerHealthView {
    private String serverName;
    private String transport;
    private Boolean available;
    private Integer toolCount;
    private Double latencyMs;
    private String errorMessage;
    private Instant checkedAt;
}
