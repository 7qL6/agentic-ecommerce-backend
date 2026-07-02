package com.ecommerce.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class RecommendationRequest {
    @NotBlank(message = "must not be blank")
    private String userId;

    @Builder.Default
    private String scene = "homepage";

    @Min(value = 1, message = "must be at least 1")
    @Max(value = 20, message = "must be at most 20")
    @Builder.Default
    private int numItems = 10;

    private String queryText;

    private Map<String, Object> context;
}
