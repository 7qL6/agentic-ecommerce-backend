package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IntentRecognitionResponse {
    private String intent;
    private double confidence;
    private Map<String, Object> slots;
    private String routingHint;
    private String strategy;
    private String errorDetail;
}
