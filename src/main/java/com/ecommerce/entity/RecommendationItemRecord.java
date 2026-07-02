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

@Getter
@Setter
@Entity
@Table(name = "recommendation_item_record")
public class RecommendationItemRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_record_id", nullable = false)
    private RecommendationRequestRecord requestRecord;

    @Column(name = "position_index", nullable = false)
    private int positionIndex;

    @Column(name = "product_id", nullable = false, length = 64)
    private String productId;

    @Column(name = "product_name", nullable = false)
    private String productName;

    @Column(name = "category", length = 128)
    private String category;

    @Column(name = "price", nullable = false)
    private double price;

    @Column(name = "brand", length = 128)
    private String brand;

    @Column(name = "seller_id", length = 64)
    private String sellerId;

    @Column(name = "stock", nullable = false)
    private int stock;

    @Column(name = "score", nullable = false)
    private double score;

    @Column(name = "tags_json", columnDefinition = "TEXT")
    private String tagsJson;

    @Column(name = "marketing_copy", columnDefinition = "TEXT")
    private String marketingCopy;
}
