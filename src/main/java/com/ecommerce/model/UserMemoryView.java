package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class UserMemoryView {
    private String userId;
    private String preferredCategory;
    private Double priceMin;
    private Double priceMax;
    private String lastIntent;
    private Instant updatedAt;
    private List<UserMemoryEventView> recentEvents;
    private List<UserPreferenceFactView> preferenceFacts;
    private List<UserTaskMemoryView> taskMemories;
}
