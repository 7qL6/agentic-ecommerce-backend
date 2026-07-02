package com.ecommerce.repository;

import com.ecommerce.entity.HarnessRunRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface HarnessRunRecordRepository extends JpaRepository<HarnessRunRecord, Long> {

    Optional<HarnessRunRecord> findByRunId(String runId);

    List<HarnessRunRecord> findTop100ByOrderByCreatedAtDesc();
}
