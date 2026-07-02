package com.ecommerce.repository;

import com.ecommerce.entity.OperationTraceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OperationTraceRecordRepository extends JpaRepository<OperationTraceRecord, Long> {
    List<OperationTraceRecord> findTop100ByTraceIdOrderByCreatedAtAsc(String traceId);

    List<OperationTraceRecord> findTop100ByOrderByCreatedAtDesc();
}
