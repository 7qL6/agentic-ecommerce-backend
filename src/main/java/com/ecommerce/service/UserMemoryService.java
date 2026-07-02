package com.ecommerce.service;

import com.ecommerce.common.TraceContext;
import com.ecommerce.entity.UserMemoryRecord;
import com.ecommerce.entity.UserMemoryEventRecord;
import com.ecommerce.entity.UserPreferenceFactRecord;
import com.ecommerce.entity.UserTaskMemoryRecord;
import com.ecommerce.model.Product;
import com.ecommerce.model.MemorySearchResultView;
import com.ecommerce.model.UserTaskMemoryRequest;
import com.ecommerce.model.UserTaskMemoryView;
import com.ecommerce.model.UserMemoryEventView;
import com.ecommerce.model.UserMemoryView;
import com.ecommerce.model.UserPreferenceFactView;
import com.ecommerce.model.UserProfile;
import com.ecommerce.repository.UserMemoryEventRecordRepository;
import com.ecommerce.repository.UserMemoryRecordRepository;
import com.ecommerce.repository.UserPreferenceFactRecordRepository;
import com.ecommerce.repository.UserTaskMemoryRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class UserMemoryService {

    private final UserMemoryRecordRepository userMemoryRecordRepository;
    private final UserMemoryEventRecordRepository userMemoryEventRecordRepository;
    private final UserPreferenceFactRecordRepository userPreferenceFactRecordRepository;
    private final UserTaskMemoryRecordRepository userTaskMemoryRecordRepository;
    private final ObjectProvider<MemoryConsolidationService> memoryConsolidationServiceProvider;
    private final ObjectProvider<KnowledgeEmbeddingProvider> embeddingProvider;

    public UserMemoryService(
            UserMemoryRecordRepository userMemoryRecordRepository,
            UserMemoryEventRecordRepository userMemoryEventRecordRepository,
            UserPreferenceFactRecordRepository userPreferenceFactRecordRepository,
            UserTaskMemoryRecordRepository userTaskMemoryRecordRepository,
            ObjectProvider<MemoryConsolidationService> memoryConsolidationServiceProvider,
            ObjectProvider<KnowledgeEmbeddingProvider> embeddingProvider) {
        this.userMemoryRecordRepository = userMemoryRecordRepository;
        this.userMemoryEventRecordRepository = userMemoryEventRecordRepository;
        this.userPreferenceFactRecordRepository = userPreferenceFactRecordRepository;
        this.userTaskMemoryRecordRepository = userTaskMemoryRecordRepository;
        this.memoryConsolidationServiceProvider = memoryConsolidationServiceProvider;
        this.embeddingProvider = embeddingProvider;
    }

    @Transactional(readOnly = true)
    public UserMemoryView getByUserId(String userId) {
        return userMemoryRecordRepository.findByUserId(userId)
                .map(this::toViewWithContext)
                .orElseGet(() -> UserMemoryView.builder().userId(userId).build());
    }

    @Transactional(readOnly = true)
    public Optional<UserMemoryView> findByUserId(String userId) {
        return userMemoryRecordRepository.findByUserId(userId).map(this::toView);
    }

    public UserProfile enrichProfile(UserProfile profile, UserMemoryView memoryView) {
        UserProfile safeProfile = profile == null ? new UserProfile() : profile;
        if (memoryView == null) {
            return safeProfile;
        }

        List<String> preferredCategories = new ArrayList<>(Optional.ofNullable(safeProfile.getPreferredCategories()).orElse(List.of()));
        if (memoryView.getPreferredCategory() != null && !memoryView.getPreferredCategory().isBlank()
                && !preferredCategories.contains(memoryView.getPreferredCategory())) {
            preferredCategories.add(0, memoryView.getPreferredCategory());
        }

        double[] baseRange = safeProfile.getPriceRange();
        double[] mergedRange = baseRange == null || baseRange.length < 2
                ? new double[]{0, 10000}
                : new double[]{baseRange[0], baseRange[1]};

        if (memoryView.getPriceMin() != null) {
            mergedRange[0] = Math.max(mergedRange[0], memoryView.getPriceMin());
        }
        if (memoryView.getPriceMax() != null) {
            mergedRange[1] = Math.min(mergedRange[1], memoryView.getPriceMax());
            if (mergedRange[1] < mergedRange[0]) {
                mergedRange[0] = memoryView.getPriceMin() != null ? memoryView.getPriceMin() : 0;
                mergedRange[1] = memoryView.getPriceMax();
            }
        }

        return UserProfile.builder()
                .userId(Optional.ofNullable(safeProfile.getUserId()).orElse(memoryView.getUserId()))
                .age(safeProfile.getAge())
                .gender(safeProfile.getGender())
                .city(safeProfile.getCity())
                .segments(safeProfile.getSegments())
                .preferredCategories(preferredCategories)
                .priceRange(mergedRange)
                .recentViews(safeProfile.getRecentViews())
                .recentPurchases(safeProfile.getRecentPurchases())
                .rfmScore(safeProfile.getRfmScore())
                .realTimeTags(safeProfile.getRealTimeTags())
                .build();
    }

    @Transactional
    public UserMemoryView updateMemory(String userId, String resolvedIntent, Map<String, Object> intentSlots, List<Product> finalProducts) {
        UserMemoryRecord record = userMemoryRecordRepository.findByUserId(userId)
                .orElseGet(() -> {
                    UserMemoryRecord created = new UserMemoryRecord();
                    created.setUserId(userId);
                    return created;
                });

        String preferredCategory = stringSlot(intentSlots, "category");
        if (preferredCategory.isBlank() && finalProducts != null && !finalProducts.isEmpty()) {
            preferredCategory = Optional.ofNullable(finalProducts.get(0).getCategory()).orElse("");
        }
        if (!preferredCategory.isBlank()) {
            record.setPreferredCategory(preferredCategory);
            upsertFact(userId, "preference", "category", preferredCategory, 0.75);
        }

        double[] inferredRange = inferPriceRange(intentSlots, finalProducts);
        if (inferredRange != null) {
            record.setPriceMin(inferredRange[0]);
            record.setPriceMax(inferredRange[1]);
            upsertFact(userId, "preference", "price_range", "%.0f-%.0f".formatted(inferredRange[0], inferredRange[1]), 0.70);
        }

        if (resolvedIntent != null && !resolvedIntent.isBlank()) {
            record.setLastIntent(resolvedIntent);
            upsertFact(userId, "intent", "last_intent", resolvedIntent, 0.60);
        }
        record.setUpdatedAt(Instant.now());

        UserMemoryView view = toView(userMemoryRecordRepository.save(record));
        appendEvent(userId, "recommendation", "orchestrator", summarizeRecommendationMemory(resolvedIntent, preferredCategory, inferredRange, finalProducts), 0.70);
        scheduleConsolidation(userId);
        return toViewWithContext(view);
    }

    @Transactional
    public UserMemoryView applyFeedback(String userId, String productCategory, Double productPrice, String feedbackType) {
        UserMemoryRecord record = userMemoryRecordRepository.findByUserId(userId)
                .orElseGet(() -> {
                    UserMemoryRecord created = new UserMemoryRecord();
                    created.setUserId(userId);
                    return created;
                });

        String normalizedType = Optional.ofNullable(feedbackType).orElse("").trim().toLowerCase();
        if ("like".equals(normalizedType)) {
            if (productCategory != null && !productCategory.isBlank()) {
                record.setPreferredCategory(productCategory);
                upsertFact(userId, "preference", "category", productCategory, 0.85);
            }
            if (productPrice != null) {
                record.setPriceMin(Math.max(0.0, productPrice - 1500.0));
                record.setPriceMax(productPrice + 1500.0);
                upsertFact(userId, "preference", "price_range", "%.0f-%.0f".formatted(Math.max(0.0, productPrice - 1500.0), productPrice + 1500.0), 0.80);
            }
        } else if ("click".equals(normalizedType)) {
            if ((record.getPreferredCategory() == null || record.getPreferredCategory().isBlank())
                    && productCategory != null && !productCategory.isBlank()) {
                record.setPreferredCategory(productCategory);
                upsertFact(userId, "preference", "category", productCategory, 0.55);
            }
            if (productPrice != null && record.getPriceMax() == null) {
                record.setPriceMin(Math.max(0.0, productPrice - 2000.0));
                record.setPriceMax(productPrice + 2000.0);
                upsertFact(userId, "preference", "price_range", "%.0f-%.0f".formatted(Math.max(0.0, productPrice - 2000.0), productPrice + 2000.0), 0.50);
            }
        } else if ("dislike".equals(normalizedType)) {
            if (productCategory != null && productCategory.equalsIgnoreCase(record.getPreferredCategory())) {
                record.setPreferredCategory(null);
                userPreferenceFactRecordRepository.deleteByUserIdAndFactTypeAndFactKey(userId, "preference", "category");
                upsertFact(userId, "negative_preference", "category", productCategory, 0.75);
            }
            if (productPrice != null
                    && record.getPriceMin() != null
                    && record.getPriceMax() != null
                    && productPrice >= record.getPriceMin()
                    && productPrice <= record.getPriceMax()) {
                record.setPriceMin(null);
                record.setPriceMax(null);
                userPreferenceFactRecordRepository.deleteByUserIdAndFactTypeAndFactKey(userId, "preference", "price_range");
                upsertFact(userId, "negative_preference", "price_point", "%.0f".formatted(productPrice), 0.65);
            }
        }

        if (!normalizedType.isBlank()) {
            record.setLastIntent("feedback_" + normalizedType);
            upsertFact(userId, "intent", "last_intent", "feedback_" + normalizedType, 0.65);
        }
        record.setUpdatedAt(Instant.now());
        appendEvent(userId, "feedback_" + normalizedType, "feedback", "User gave %s feedback for category=%s price=%s".formatted(normalizedType, productCategory, productPrice), 0.80);
        scheduleConsolidation(userId);
        return toViewWithContext(userMemoryRecordRepository.save(record));
    }

    @Transactional(readOnly = true)
    public List<String> retrieveRelevantMemory(String userId, String query) {
        String normalizedQuery = Optional.ofNullable(query).orElse("").toLowerCase();
        List<String> facts = userPreferenceFactRecordRepository.findTop20ByUserIdOrderByUpdatedAtDesc(userId).stream()
                .filter(fact -> normalizedQuery.isBlank()
                        || fact.getFactKey().toLowerCase().contains(normalizedQuery)
                        || fact.getFactValue().toLowerCase().contains(normalizedQuery)
                        || normalizedQuery.contains(fact.getFactValue().toLowerCase()))
                .map(fact -> "%s.%s=%s confidence=%.2f".formatted(
                        fact.getFactType(),
                        fact.getFactKey(),
                        fact.getFactValue(),
                        fact.getConfidence()))
                .toList();
        List<String> tasks = userTaskMemoryRecordRepository.findTop20ByUserIdOrderByUpdatedAtDesc(userId).stream()
                .filter(task -> normalizedQuery.isBlank()
                        || task.getGoal().toLowerCase().contains(normalizedQuery)
                        || task.getOutcomeSummary().toLowerCase().contains(normalizedQuery)
                        || normalizedQuery.contains(task.getWorkflow().toLowerCase()))
                .map(task -> "task.%s status=%s goal=%s outcome=%s next=%s importance=%.2f".formatted(
                        task.getWorkflow(),
                        task.getStatus(),
                        task.getGoal(),
                        task.getOutcomeSummary(),
                        Optional.ofNullable(task.getNextAction()).orElse(""),
                        task.getImportance()))
                .toList();
        List<String> events = userMemoryEventRecordRepository.findTop10ByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(event -> "%s from %s: %s".formatted(event.getEventType(), event.getSource(), event.getSummary()))
                .toList();
        List<String> merged = new ArrayList<>();
        merged.addAll(facts);
        merged.addAll(tasks);
        merged.addAll(events);
        return merged.stream().limit(12).toList();
    }

    @Transactional(readOnly = true)
    public List<MemorySearchResultView> searchMemory(String userId, String query, int limit) {
        int resolvedLimit = limit <= 0 ? 12 : Math.min(limit, 50);
        List<MemorySearchResultView> candidates = new ArrayList<>();

        userPreferenceFactRecordRepository.findTop50ByUserIdOrderByUpdatedAtDesc(userId)
                .forEach(fact -> candidates.add(MemorySearchResultView.builder()
                        .memoryType(fact.getFactType())
                        .key(fact.getFactKey())
                        .value(fact.getFactValue())
                        .source("fact")
                        .confidence(fact.getConfidence())
                        .importance(fact.getConfidence())
                        .updatedAt(fact.getUpdatedAt())
                        .build()));

        userTaskMemoryRecordRepository.findTop50ByUserIdOrderByUpdatedAtDesc(userId)
                .forEach(task -> candidates.add(MemorySearchResultView.builder()
                        .memoryType("task")
                        .key(task.getWorkflow() + "." + task.getStatus())
                        .value("goal=%s outcome=%s next=%s".formatted(
                                safeText(task.getGoal(), ""),
                                safeText(task.getOutcomeSummary(), ""),
                                safeText(task.getNextAction(), "")))
                        .source("task_memory")
                        .traceId(task.getTraceId())
                        .confidence(task.getImportance())
                        .importance(task.getImportance())
                        .updatedAt(task.getUpdatedAt())
                        .build()));

        userMemoryEventRecordRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId)
                .forEach(event -> candidates.add(MemorySearchResultView.builder()
                        .memoryType("event")
                        .key(event.getEventType())
                        .value(event.getSummary())
                        .source(event.getSource())
                        .traceId(event.getTraceId())
                        .confidence(event.getConfidence())
                        .importance(event.getConfidence())
                        .updatedAt(event.getCreatedAt())
                        .build()));

        return candidates.stream()
                .map(candidate -> candidate.toBuilder()
                        .relevanceScore(scoreMemoryCandidate(query, candidate))
                        .build())
                .filter(candidate -> candidate.getRelevanceScore() > 0.0)
                .sorted(Comparator.comparing(MemorySearchResultView::getRelevanceScore).reversed())
                .limit(resolvedLimit)
                .toList();
    }

    @Transactional
    public void forgetUserMemory(String userId) {
        userTaskMemoryRecordRepository.deleteByUserId(userId);
        userPreferenceFactRecordRepository.deleteByUserId(userId);
        userMemoryEventRecordRepository.deleteByUserId(userId);
        userMemoryRecordRepository.deleteByUserId(userId);
    }

    @Transactional
    public UserTaskMemoryView rememberTask(String userId, UserTaskMemoryRequest request) {
        UserTaskMemoryRecord record = new UserTaskMemoryRecord();
        record.setTaskId(UUID.randomUUID().toString());
        record.setUserId(userId);
        record.setTraceId(Optional.ofNullable(request.getTraceId()).filter(value -> !value.isBlank()).orElseGet(TraceContext::currentTraceId));
        record.setGoal(safeText(request.getGoal(), "User task"));
        record.setWorkflow(safeText(request.getWorkflow(), "unknown"));
        record.setStatus(safeText(request.getStatus(), "OPEN"));
        record.setOutcomeSummary(safeText(request.getOutcomeSummary(), "No outcome recorded."));
        record.setNextAction(request.getNextAction());
        record.setImportance(request.getImportance() == null ? inferImportance(request) : clamp(request.getImportance(), 0.0, 1.0));
        Instant now = Instant.now();
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        UserTaskMemoryRecord saved = userTaskMemoryRecordRepository.save(record);
        appendEvent(userId, "task_memory", "memory", "Task memory recorded: %s -> %s".formatted(saved.getGoal(), saved.getOutcomeSummary()), saved.getImportance());
        scheduleConsolidation(userId);
        return toTaskMemoryView(saved);
    }

    @Transactional(readOnly = true)
    public List<UserTaskMemoryView> getTaskMemories(String userId) {
        return userTaskMemoryRecordRepository.findTop20ByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(this::toTaskMemoryView)
                .toList();
    }

    private double[] inferPriceRange(Map<String, Object> intentSlots, List<Product> finalProducts) {
        String pricePreference = stringSlot(intentSlots, "pricePreference");
        if ("budget".equals(pricePreference)) {
            return new double[]{0, 4000};
        }
        if ("premium".equals(pricePreference)) {
            return new double[]{5000, 10000};
        }
        if (finalProducts == null || finalProducts.isEmpty()) {
            return null;
        }

        double min = finalProducts.stream().mapToDouble(Product::getPrice).min().orElse(0);
        double max = finalProducts.stream().mapToDouble(Product::getPrice).max().orElse(10000);
        return new double[]{min, max};
    }

    private String stringSlot(Map<String, Object> intentSlots, String key) {
        if (intentSlots == null) {
            return "";
        }
        Object value = intentSlots.get(key);
        return value instanceof String text ? text : "";
    }

    private UserMemoryView toView(UserMemoryRecord record) {
        return UserMemoryView.builder()
                .userId(record.getUserId())
                .preferredCategory(record.getPreferredCategory())
                .priceMin(record.getPriceMin())
                .priceMax(record.getPriceMax())
                .lastIntent(record.getLastIntent())
                .updatedAt(record.getUpdatedAt())
                .build();
    }

    private UserMemoryView toViewWithContext(UserMemoryRecord record) {
        return toViewWithContext(toView(record));
    }

    private UserMemoryView toViewWithContext(UserMemoryView view) {
        return view.toBuilder()
                .recentEvents(userMemoryEventRecordRepository.findTop10ByUserIdOrderByCreatedAtDesc(view.getUserId()).stream()
                        .map(this::toEventView)
                        .toList())
                .preferenceFacts(userPreferenceFactRecordRepository.findTop20ByUserIdOrderByUpdatedAtDesc(view.getUserId()).stream()
                        .map(this::toFactView)
                        .toList())
                .taskMemories(userTaskMemoryRecordRepository.findTop10ByUserIdOrderByUpdatedAtDesc(view.getUserId()).stream()
                        .map(this::toTaskMemoryView)
                        .toList())
                .build();
    }

    private void appendEvent(String userId, String eventType, String source, String summary, double confidence) {
        UserMemoryEventRecord event = new UserMemoryEventRecord();
        event.setUserId(userId);
        event.setEventType(eventType);
        event.setSource(source);
        event.setTraceId(TraceContext.currentTraceId());
        event.setSummary(summary == null || summary.isBlank() ? "No summary available." : summary);
        event.setConfidence(confidence);
        event.setCreatedAt(Instant.now());
        userMemoryEventRecordRepository.save(event);
    }

    private void upsertFact(String userId, String factType, String factKey, String factValue, double confidence) {
        if (factValue == null || factValue.isBlank()) {
            return;
        }
        UserPreferenceFactRecord fact = userPreferenceFactRecordRepository
                .findByUserIdAndFactTypeAndFactKey(userId, factType, factKey)
                .orElseGet(UserPreferenceFactRecord::new);
        fact.setUserId(userId);
        fact.setFactType(factType);
        fact.setFactKey(factKey);
        fact.setFactValue(factValue);
        fact.setConfidence(confidence);
        fact.setUpdatedAt(Instant.now());
        userPreferenceFactRecordRepository.save(fact);
    }

    private double scoreMemoryCandidate(String query, MemorySearchResultView candidate) {
        String normalizedQuery = Optional.ofNullable(query).orElse("").trim().toLowerCase();
        String text = searchableMemoryText(candidate);
        double semantic = semanticSimilarity(normalizedQuery, text);
        double lexical = lexicalScore(normalizedQuery, text);
        double importance = Optional.ofNullable(candidate.getImportance()).orElse(0.5);
        double freshness = freshnessScore(candidate.getUpdatedAt());
        if (normalizedQuery.isBlank()) {
            return roundScore((importance * 0.70) + (freshness * 0.30));
        }
        return roundScore((semantic * 0.45) + (lexical * 0.35) + (importance * 0.15) + (freshness * 0.05));
    }

    private String searchableMemoryText(MemorySearchResultView candidate) {
        return "%s %s %s %s".formatted(
                safeText(candidate.getMemoryType(), ""),
                safeText(candidate.getKey(), ""),
                safeText(candidate.getValue(), ""),
                safeText(candidate.getSource(), "")).toLowerCase();
    }

    private double semanticSimilarity(String query, String text) {
        if (query.isBlank() || text.isBlank()) {
            return 0.0;
        }
        KnowledgeEmbeddingProvider provider = embeddingProvider.getIfAvailable();
        if (provider == null) {
            return 0.0;
        }
        double[] left = provider.embed(query);
        double[] right = provider.embed(text);
        if (left.length == 0 || left.length != right.length) {
            return 0.0;
        }
        double dot = 0.0;
        double leftNorm = 0.0;
        double rightNorm = 0.0;
        for (int i = 0; i < left.length; i++) {
            dot += left[i] * right[i];
            leftNorm += left[i] * left[i];
            rightNorm += right[i] * right[i];
        }
        if (leftNorm == 0.0 || rightNorm == 0.0) {
            return 0.0;
        }
        return Math.max(0.0, dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm)));
    }

    private double lexicalScore(String query, String text) {
        if (query.isBlank()) {
            return 0.0;
        }
        if (text.contains(query)) {
            return 1.0;
        }
        String[] tokens = query.split("\\s+");
        int hits = 0;
        for (String token : tokens) {
            if (!token.isBlank() && text.contains(token)) {
                hits++;
            }
        }
        return tokens.length == 0 ? 0.0 : hits / (double) tokens.length;
    }

    private double freshnessScore(Instant updatedAt) {
        if (updatedAt == null) {
            return 0.2;
        }
        long ageSeconds = Math.max(0, Instant.now().getEpochSecond() - updatedAt.getEpochSecond());
        double ageDays = ageSeconds / 86400.0;
        return Math.max(0.15, Math.exp(-ageDays / 30.0));
    }

    private double roundScore(double score) {
        return Math.round(Math.max(0.0, Math.min(1.0, score)) * 10000.0) / 10000.0;
    }

    private String summarizeRecommendationMemory(String resolvedIntent, String preferredCategory, double[] range, List<Product> products) {
        String productIds = products == null ? "" : products.stream()
                .limit(3)
                .map(Product::getProductId)
                .toList()
                .toString();
        String rangeText = range == null ? "unknown" : "%.0f-%.0f".formatted(range[0], range[1]);
        return "intent=%s category=%s priceRange=%s products=%s".formatted(resolvedIntent, preferredCategory, rangeText, productIds);
    }

    private UserMemoryEventView toEventView(UserMemoryEventRecord record) {
        return UserMemoryEventView.builder()
                .traceId(record.getTraceId())
                .eventType(record.getEventType())
                .source(record.getSource())
                .summary(record.getSummary())
                .confidence(record.getConfidence())
                .createdAt(record.getCreatedAt())
                .build();
    }

    private UserPreferenceFactView toFactView(UserPreferenceFactRecord record) {
        return UserPreferenceFactView.builder()
                .factType(record.getFactType())
                .factKey(record.getFactKey())
                .factValue(record.getFactValue())
                .confidence(record.getConfidence())
                .updatedAt(record.getUpdatedAt())
                .build();
    }

    private UserTaskMemoryView toTaskMemoryView(UserTaskMemoryRecord record) {
        return UserTaskMemoryView.builder()
                .taskId(record.getTaskId())
                .userId(record.getUserId())
                .traceId(record.getTraceId())
                .goal(record.getGoal())
                .workflow(record.getWorkflow())
                .status(record.getStatus())
                .outcomeSummary(record.getOutcomeSummary())
                .nextAction(record.getNextAction())
                .importance(record.getImportance())
                .createdAt(record.getCreatedAt())
                .updatedAt(record.getUpdatedAt())
                .build();
    }

    private String safeText(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private double inferImportance(UserTaskMemoryRequest request) {
        String status = Optional.ofNullable(request.getStatus()).orElse("").toLowerCase();
        if ("error".equals(status) || "blocked".equals(status)) {
            return 0.9;
        }
        if ("success".equals(status) || "done".equals(status)) {
            return 0.65;
        }
        return 0.55;
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private void scheduleConsolidation(String userId) {
        memoryConsolidationServiceProvider.ifAvailable(service -> service.consolidateAsync(userId));
    }
}
