package com.ecommerce.service;

import com.ecommerce.entity.RecommendationItemRecord;
import com.ecommerce.entity.RecommendationRequestRecord;
import com.ecommerce.entity.UserFeedbackRecord;
import com.ecommerce.exception.ResourceNotFoundException;
import com.ecommerce.model.UserFeedbackRequest;
import com.ecommerce.model.UserFeedbackResponse;
import com.ecommerce.model.UserMemoryView;
import com.ecommerce.repository.RecommendationRequestRecordRepository;
import com.ecommerce.repository.UserFeedbackRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class UserFeedbackService {

    private static final Set<String> SUPPORTED_FEEDBACK_TYPES = Set.of("click", "like", "dislike");

    private final RecommendationRequestRecordRepository recommendationRequestRecordRepository;
    private final UserFeedbackRecordRepository userFeedbackRecordRepository;
    private final UserMemoryService userMemoryService;

    public UserFeedbackService(
            RecommendationRequestRecordRepository recommendationRequestRecordRepository,
            UserFeedbackRecordRepository userFeedbackRecordRepository,
            UserMemoryService userMemoryService) {
        this.recommendationRequestRecordRepository = recommendationRequestRecordRepository;
        this.userFeedbackRecordRepository = userFeedbackRecordRepository;
        this.userMemoryService = userMemoryService;
    }

    @Transactional
    public UserFeedbackResponse submit(UserFeedbackRequest request) {
        String feedbackType = normalizeFeedbackType(request.getFeedbackType());
        RecommendationRequestRecord record = recommendationRequestRecordRepository.findByRequestId(request.getRequestId())
                .orElseThrow(() -> new ResourceNotFoundException("Recommendation record not found for requestId=" + request.getRequestId()));

        if (!record.getUserId().equals(request.getUserId())) {
            throw new IllegalArgumentException("requestId does not belong to userId=" + request.getUserId());
        }

        RecommendationItemRecord item = record.getItems().stream()
                .filter(candidate -> request.getProductId().equals(candidate.getProductId()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Product " + request.getProductId() + " not found in requestId=" + request.getRequestId()));

        UserFeedbackRecord feedbackRecord = new UserFeedbackRecord();
        feedbackRecord.setUserId(request.getUserId());
        feedbackRecord.setRequestId(request.getRequestId());
        feedbackRecord.setProductId(request.getProductId());
        feedbackRecord.setFeedbackType(feedbackType);
        feedbackRecord.setProductCategory(item.getCategory());
        feedbackRecord.setProductPrice(item.getPrice());
        feedbackRecord.setCreatedAt(Instant.now());
        userFeedbackRecordRepository.save(feedbackRecord);

        UserMemoryView updatedMemory = userMemoryService.applyFeedback(
                request.getUserId(),
                item.getCategory(),
                item.getPrice(),
                feedbackType
        );

        return UserFeedbackResponse.builder()
                .userId(request.getUserId())
                .requestId(request.getRequestId())
                .productId(request.getProductId())
                .feedbackType(feedbackType)
                .createdAt(feedbackRecord.getCreatedAt())
                .updatedMemory(updatedMemory)
                .build();
    }

    private String normalizeFeedbackType(String feedbackType) {
        String normalized = feedbackType == null ? "" : feedbackType.trim().toLowerCase(Locale.ROOT);
        if (!SUPPORTED_FEEDBACK_TYPES.contains(normalized)) {
            throw new IllegalArgumentException("feedbackType must be one of " + List.of("click", "like", "dislike"));
        }
        return normalized;
    }
}
