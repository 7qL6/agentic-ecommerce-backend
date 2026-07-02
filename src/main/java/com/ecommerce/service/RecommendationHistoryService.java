package com.ecommerce.service;

import com.ecommerce.entity.AgentExecutionTraceRecord;
import com.ecommerce.entity.RecommendationItemRecord;
import com.ecommerce.entity.RecommendationRequestRecord;
import com.ecommerce.exception.ResourceNotFoundException;
import com.ecommerce.model.AgentExecutionTraceView;
import com.ecommerce.model.AgentResult;
import com.ecommerce.model.Product;
import com.ecommerce.model.RecommendationHistoryResponse;
import com.ecommerce.model.RecommendationItemView;
import com.ecommerce.model.RecommendationRequest;
import com.ecommerce.model.RecommendationResponse;
import com.ecommerce.repository.RecommendationRequestRecordRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.Comparator;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class RecommendationHistoryService {

    private final RecommendationRequestRecordRepository requestRecordRepository;
    private final ObjectMapper objectMapper;

    public RecommendationHistoryService(
            RecommendationRequestRecordRepository requestRecordRepository,
            ObjectMapper objectMapper) {
        this.requestRecordRepository = requestRecordRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void saveRecommendation(RecommendationRequest request, RecommendationResponse response) {
        RecommendationRequestRecord record = new RecommendationRequestRecord();
        record.setRequestId(response.getRequestId());
        record.setUserId(response.getUserId());
        record.setScene(Optional.ofNullable(request.getScene()).orElse("homepage"));
        record.setNumItems(request.getNumItems());
        record.setExperimentGroup(response.getExperimentGroup());
        record.setTotalLatencyMs(response.getTotalLatencyMs());
        record.setCreatedAt(response.getTimestamp());
        Instant traceCreatedAt = Optional.ofNullable(response.getTimestamp()).orElseGet(Instant::now);

        Map<String, String> marketingCopyByProductId = Optional.ofNullable(response.getMarketingCopies())
                .orElse(List.of())
                .stream()
                .collect(Collectors.toMap(
                        copy -> copy.getOrDefault("product_id", ""),
                        copy -> copy.getOrDefault("copy", ""),
                        (left, right) -> left
                ));

        List<Product> products = Optional.ofNullable(response.getProducts()).orElse(List.of());
        for (int index = 0; index < products.size(); index++) {
            Product product = products.get(index);
            RecommendationItemRecord itemRecord = new RecommendationItemRecord();
            itemRecord.setPositionIndex(index + 1);
            itemRecord.setProductId(product.getProductId());
            itemRecord.setProductName(product.getName());
            itemRecord.setCategory(product.getCategory());
            itemRecord.setPrice(product.getPrice());
            itemRecord.setBrand(product.getBrand());
            itemRecord.setSellerId(product.getSellerId());
            itemRecord.setStock(product.getStock());
            itemRecord.setScore(product.getScore());
            itemRecord.setTagsJson(writeTags(product.getTags()));
            itemRecord.setMarketingCopy(marketingCopyByProductId.getOrDefault(product.getProductId(), ""));
            record.addItem(itemRecord);
        }

        Optional.ofNullable(response.getAgentResults())
                .orElse(Map.of())
                .forEach((stage, agentResult) -> record.addTrace(toTraceRecord(response.getRequestId(), traceCreatedAt, stage, agentResult)));

        requestRecordRepository.save(record);
    }

    @Transactional(readOnly = true)
    public RecommendationHistoryResponse getByRequestId(String requestId) {
        RecommendationRequestRecord record = findRecord(requestId);
        List<RecommendationItemView> items = toItemViews(record);
        List<AgentExecutionTraceView> traces = toTraceViews(record);

        return RecommendationHistoryResponse.builder()
                .requestId(record.getRequestId())
                .userId(record.getUserId())
                .scene(record.getScene())
                .numItems(record.getNumItems())
                .experimentGroup(record.getExperimentGroup())
                .totalLatencyMs(record.getTotalLatencyMs())
                .createdAt(record.getCreatedAt())
                .items(items)
                .traces(traces)
                .build();
    }

    @Transactional(readOnly = true)
    public List<AgentExecutionTraceView> getTracesByRequestId(String requestId) {
        return toTraceViews(findRecord(requestId));
    }

    private RecommendationRequestRecord findRecord(String requestId) {
        return requestRecordRepository.findByRequestId(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Recommendation record not found for requestId=" + requestId));
    }

    private List<RecommendationItemView> toItemViews(RecommendationRequestRecord record) {
        return record.getItems().stream()
                .sorted(Comparator.comparingInt(RecommendationItemRecord::getPositionIndex))
                .map(item -> RecommendationItemView.builder()
                        .position(item.getPositionIndex())
                        .product(Product.builder()
                                .productId(item.getProductId())
                                .name(item.getProductName())
                                .category(item.getCategory())
                                .price(item.getPrice())
                                .brand(item.getBrand())
                                .sellerId(item.getSellerId())
                                .stock(item.getStock())
                                .score(item.getScore())
                                .tags(readTags(item.getTagsJson()))
                                .build())
                        .marketingCopy(item.getMarketingCopy())
                        .build())
                .toList();
    }

    private List<AgentExecutionTraceView> toTraceViews(RecommendationRequestRecord record) {
        return record.getTraces().stream()
                .sorted(Comparator.comparingInt((AgentExecutionTraceRecord trace) -> stageOrder(trace.getStage()))
                        .thenComparing(AgentExecutionTraceRecord::getCreatedAt)
                        .thenComparing(AgentExecutionTraceRecord::getAgentName))
                .map(trace -> AgentExecutionTraceView.builder()
                        .requestId(trace.getRequestId())
                        .agentName(trace.getAgentName())
                        .stage(trace.getStage())
                        .status(trace.getStatus())
                        .latencyMs(trace.getLatencyMs())
                        .errorMessage(trace.getErrorMessage())
                        .fallbackUsed(trace.isFallbackUsed())
                        .createdAt(trace.getCreatedAt())
                        .build())
                .toList();
    }

    private AgentExecutionTraceRecord toTraceRecord(String requestId, Instant createdAt, String stage, AgentResult agentResult) {
        AgentExecutionTraceRecord traceRecord = new AgentExecutionTraceRecord();
        traceRecord.setRequestId(requestId);
        traceRecord.setAgentName(Optional.ofNullable(agentResult.getAgentName()).orElse("unknown"));
        traceRecord.setStage(Optional.ofNullable(stage).orElse("unknown"));
        traceRecord.setStatus(agentResult.isSuccess() ? "SUCCESS" : "FALLBACK");
        traceRecord.setLatencyMs(agentResult.getLatencyMs());
        traceRecord.setErrorMessage(agentResult.getError());
        traceRecord.setFallbackUsed(!agentResult.isSuccess());
        traceRecord.setCreatedAt(createdAt);
        return traceRecord;
    }

    private int stageOrder(String stage) {
        return switch (Optional.ofNullable(stage).orElse("unknown")) {
            case "intent" -> 1;
            case "user_profile" -> 2;
            case "product_recall" -> 3;
            case "rerank" -> 4;
            case "inventory" -> 5;
            case "marketing_copy" -> 6;
            case "critic" -> 7;
            default -> 99;
        };
    }

    private String writeTags(List<String> tags) {
        try {
            return objectMapper.writeValueAsString(Optional.ofNullable(tags).orElse(List.of()));
        } catch (Exception exception) {
            return "[]";
        }
    }

    private List<String> readTags(String tagsJson) {
        try {
            if (tagsJson == null || tagsJson.isBlank()) {
                return List.of();
            }
            return objectMapper.readValue(tagsJson, new TypeReference<>() {
            });
        } catch (Exception exception) {
            return Collections.emptyList();
        }
    }
}
