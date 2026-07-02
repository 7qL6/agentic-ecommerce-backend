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
public class UserPreferenceFactView {
    private String factType;
    private String factKey;
    private String factValue;
    private Double confidence;
    private Instant updatedAt;
}
