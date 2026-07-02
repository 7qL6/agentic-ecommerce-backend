package com.ecommerce.repository;

import com.ecommerce.entity.ToolAuditRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ToolAuditRecordRepository extends JpaRepository<ToolAuditRecord, Long> {

    List<ToolAuditRecord> findTop100ByOrderByCreatedAtDesc();
}
