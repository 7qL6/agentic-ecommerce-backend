package com.ecommerce.repository;

import com.ecommerce.entity.UserMemoryEventRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserMemoryEventRecordRepository extends JpaRepository<UserMemoryEventRecord, Long> {

    List<UserMemoryEventRecord> findTop10ByUserIdOrderByCreatedAtDesc(String userId);

    List<UserMemoryEventRecord> findTop50ByUserIdOrderByCreatedAtDesc(String userId);

    void deleteByUserId(String userId);
}
