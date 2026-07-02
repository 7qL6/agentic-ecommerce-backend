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
@Table(name = "tool_audit_record")
public class ToolAuditRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "audit_id", nullable = false, unique = true, length = 64)
    private String auditId;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    @Column(name = "tool_name", nullable = false, length = 128)
    private String toolName;

    @Column(name = "provider", nullable = false, length = 64)
    private String provider;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "decision", nullable = false, length = 32)
    private String decision;

    @Column(name = "reason", length = 1024)
    private String reason;

    @Lob
    @Column(name = "arguments_json", nullable = false)
    private String argumentsJson;

    @Lob
    @Column(name = "output_summary")
    private String outputSummary;

    @Column(name = "latency_ms", nullable = false)
    private double latencyMs;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
