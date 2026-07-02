package com.ecommerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(name = "harness_run_record")
public class HarnessRunRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false, unique = true, length = 64)
    private String runId;

    @Column(name = "parent_run_id", length = 64)
    private String parentRunId;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    @Column(name = "workflow", nullable = false, length = 32)
    private String workflow;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "query_text", nullable = false, length = 2048)
    private String queryText;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "latency_ms", nullable = false)
    private double latencyMs;

    @Lob
    @Column(name = "request_json", nullable = false)
    private String requestJson;

    @Lob
    @Column(name = "response_payload_json", nullable = false)
    private String responsePayloadJson;

    @Lob
    @Column(name = "trajectory_json", nullable = false)
    private String trajectoryJson;

    @Lob
    @Column(name = "tool_traces_json", nullable = false)
    private String toolTracesJson;

    @Column(name = "error_message", length = 2048)
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
