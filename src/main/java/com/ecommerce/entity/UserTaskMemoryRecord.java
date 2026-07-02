package com.ecommerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(name = "user_task_memory_record")
public class UserTaskMemoryRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "task_id", nullable = false, unique = true, length = 64)
    private String taskId;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    @Column(name = "goal", nullable = false, length = 1024)
    private String goal;

    @Column(name = "workflow", nullable = false, length = 64)
    private String workflow;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "outcome_summary", nullable = false, length = 1024)
    private String outcomeSummary;

    @Column(name = "next_action", length = 512)
    private String nextAction;

    @Column(name = "importance", nullable = false)
    private double importance;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
