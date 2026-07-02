package com.ecommerce.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Entity
@Table(name = "recommendation_request_record")
public class RecommendationRequestRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_id", nullable = false, unique = true, length = 64)
    private String requestId;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "scene", nullable = false, length = 64)
    private String scene;

    @Column(name = "num_items", nullable = false)
    private int numItems;

    @Column(name = "experiment_group", nullable = false, length = 64)
    private String experimentGroup;

    @Column(name = "total_latency_ms", nullable = false)
    private double totalLatencyMs;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "requestRecord", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<RecommendationItemRecord> items = new ArrayList<>();

    @OneToMany(mappedBy = "requestRecord", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<AgentExecutionTraceRecord> traces = new ArrayList<>();

    public void addItem(RecommendationItemRecord item) {
        items.add(item);
        item.setRequestRecord(this);
    }

    public void addTrace(AgentExecutionTraceRecord trace) {
        traces.add(trace);
        trace.setRequestRecord(this);
    }
}
