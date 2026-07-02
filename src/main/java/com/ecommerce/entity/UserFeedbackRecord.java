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
@Table(name = "user_feedback_record")
public class UserFeedbackRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "request_id", nullable = false, length = 64)
    private String requestId;

    @Column(name = "product_id", nullable = false, length = 64)
    private String productId;

    @Column(name = "feedback_type", nullable = false, length = 32)
    private String feedbackType;

    @Column(name = "product_category", length = 128)
    private String productCategory;

    @Column(name = "product_price")
    private Double productPrice;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
