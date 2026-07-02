package com.ecommerce.model;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RagDocumentIngestRequest {

    @NotBlank(message = "must not be blank")
    private String sourceId;

    @Builder.Default
    private String sourceType = "document";

    @NotBlank(message = "must not be blank")
    private String title;

    private String productId;

    @NotBlank(message = "must not be blank")
    private String content;

    private String version;
    private String trustLevel;
    private List<String> tags;
}
