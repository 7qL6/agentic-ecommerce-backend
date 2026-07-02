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
public class UserFeedbackRequest {

    @NotBlank(message = "must not be blank")
    private String userId;

    @NotBlank(message = "must not be blank")
    private String requestId;

    @NotBlank(message = "must not be blank")
    private String productId;

    @NotBlank(message = "must not be blank")
    private String feedbackType;
}
