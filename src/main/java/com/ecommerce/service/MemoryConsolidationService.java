package com.ecommerce.service;

import com.ecommerce.entity.UserMemoryEventRecord;
import com.ecommerce.entity.UserPreferenceFactRecord;
import com.ecommerce.entity.UserTaskMemoryRecord;
import com.ecommerce.repository.UserMemoryEventRecordRepository;
import com.ecommerce.repository.UserPreferenceFactRecordRepository;
import com.ecommerce.repository.UserTaskMemoryRecordRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class MemoryConsolidationService {

    private final UserMemoryEventRecordRepository userMemoryEventRecordRepository;
    private final UserPreferenceFactRecordRepository userPreferenceFactRecordRepository;
    private final UserTaskMemoryRecordRepository userTaskMemoryRecordRepository;

    public MemoryConsolidationService(
            UserMemoryEventRecordRepository userMemoryEventRecordRepository,
            UserPreferenceFactRecordRepository userPreferenceFactRecordRepository,
            UserTaskMemoryRecordRepository userTaskMemoryRecordRepository) {
        this.userMemoryEventRecordRepository = userMemoryEventRecordRepository;
        this.userPreferenceFactRecordRepository = userPreferenceFactRecordRepository;
        this.userTaskMemoryRecordRepository = userTaskMemoryRecordRepository;
    }

    @Async("agentTaskExecutor")
    @Transactional
    public void consolidateAsync(String userId) {
        List<UserMemoryEventRecord> events = userMemoryEventRecordRepository.findTop10ByUserIdOrderByCreatedAtDesc(userId);
        if (events.isEmpty()) {
            return;
        }
        String summary = events.stream()
                .limit(5)
                .map(event -> event.getEventType() + ": " + event.getSummary())
                .reduce((left, right) -> left + " | " + right)
                .orElse("");
        if (summary.isBlank()) {
            return;
        }

        UserPreferenceFactRecord fact = userPreferenceFactRecordRepository
                .findByUserIdAndFactTypeAndFactKey(userId, "summary", "recent_behavior")
                .orElseGet(UserPreferenceFactRecord::new);
        fact.setUserId(userId);
        fact.setFactType("summary");
        fact.setFactKey("recent_behavior");
        fact.setFactValue(summary.length() > 500 ? summary.substring(0, 500) : summary);
        fact.setConfidence(0.65);
        fact.setUpdatedAt(Instant.now());
        userPreferenceFactRecordRepository.save(fact);
        createReflectionFact(userId, events);
    }

    private void createReflectionFact(String userId, List<UserMemoryEventRecord> events) {
        List<UserTaskMemoryRecord> tasks = userTaskMemoryRecordRepository.findTop10ByUserIdOrderByUpdatedAtDesc(userId);
        String taskSummary = tasks.stream()
                .limit(3)
                .map(task -> "%s[%s]: %s".formatted(task.getWorkflow(), task.getStatus(), task.getGoal()))
                .reduce((left, right) -> left + " | " + right)
                .orElse("no active task memory");
        long errorEvents = events.stream()
                .filter(event -> event.getEventType() != null && event.getEventType().toLowerCase().contains("error"))
                .count();
        String reflection = "Recent tasks: %s. Recent error signals: %d. Prefer continuity with prior user goals and verify unresolved tasks before new recommendations."
                .formatted(taskSummary, errorEvents);

        UserPreferenceFactRecord fact = userPreferenceFactRecordRepository
                .findByUserIdAndFactTypeAndFactKey(userId, "reflection", "task_continuity")
                .orElseGet(UserPreferenceFactRecord::new);
        fact.setUserId(userId);
        fact.setFactType("reflection");
        fact.setFactKey("task_continuity");
        fact.setFactValue(reflection.length() > 500 ? reflection.substring(0, 500) : reflection);
        fact.setConfidence(0.70);
        fact.setUpdatedAt(Instant.now());
        userPreferenceFactRecordRepository.save(fact);
    }
}
