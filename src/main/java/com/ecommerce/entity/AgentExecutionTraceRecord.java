package com.ecommerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(name = "agent_execution_trace_record")
public class AgentExecutionTraceRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_record_id", nullable = false)
    private RecommendationRequestRecord requestRecord;

    @Column(name = "request_id", nullable = false, length = 64)
    private String requestId;

    @Column(name = "agent_name", nullable = false, length = 64)
    private String agentName;

    @Column(name = "stage", nullable = false, length = 64)
    private String stage;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "latency_ms", nullable = false)
    private double latencyMs;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "fallback_used", nullable = false)
    private boolean fallbackUsed;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
