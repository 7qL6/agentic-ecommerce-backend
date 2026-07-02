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
public class IntentRecognitionRequest {

    @NotBlank(message = "must not be blank")
    private String queryText;

    @Builder.Default
    private String scene = "homepage";

    private Map<String, Object> context;
}
