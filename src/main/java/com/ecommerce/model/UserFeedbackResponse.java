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
public class UserFeedbackResponse {
    private String userId;
    private String requestId;
    private String productId;
    private String feedbackType;
    private Instant createdAt;
    private UserMemoryView updatedMemory;
}
