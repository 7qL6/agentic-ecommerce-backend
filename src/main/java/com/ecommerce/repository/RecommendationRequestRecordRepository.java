package com.ecommerce.repository;

import com.ecommerce.entity.RecommendationRequestRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RecommendationRequestRecordRepository extends JpaRepository<RecommendationRequestRecord, Long> {

    Optional<RecommendationRequestRecord> findByRequestId(String requestId);
}
