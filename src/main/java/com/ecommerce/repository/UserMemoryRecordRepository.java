package com.ecommerce.repository;

import com.ecommerce.entity.UserMemoryRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserMemoryRecordRepository extends JpaRepository<UserMemoryRecord, Long> {

    Optional<UserMemoryRecord> findByUserId(String userId);

    void deleteByUserId(String userId);
}
