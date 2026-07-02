package com.ecommerce.model;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgenticRecommendationRequest {

    @NotBlank(message = "must not be blank")
    private String userId;

    @NotBlank(message = "must not be blank")
    private String queryText;
}
