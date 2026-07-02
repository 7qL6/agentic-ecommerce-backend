package com.ecommerce.model;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HarnessRunRequest {

    @NotBlank
    private String userId;

    @NotBlank
    private String queryText;

    @Builder.Default
    private String workflow = "planner";

    @Builder.Default
    private Integer numItems = 3;

    @Builder.Default
    private Map<String, Object> context = Map.of();
}
