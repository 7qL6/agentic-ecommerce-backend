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
@Table(name = "user_preference_fact_record")
public class UserPreferenceFactRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "fact_type", nullable = false, length = 64)
    private String factType;

    @Column(name = "fact_key", nullable = false, length = 128)
    private String factKey;

    @Column(name = "fact_value", nullable = false, length = 512)
    private String factValue;

    @Column(name = "confidence")
    private Double confidence;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
