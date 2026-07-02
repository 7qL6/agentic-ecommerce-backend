package com.ecommerce.repository;

import com.ecommerce.entity.UserTaskMemoryRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserTaskMemoryRecordRepository extends JpaRepository<UserTaskMemoryRecord, Long> {

    List<UserTaskMemoryRecord> findTop10ByUserIdOrderByUpdatedAtDesc(String userId);

    List<UserTaskMemoryRecord> findTop20ByUserIdOrderByUpdatedAtDesc(String userId);

    List<UserTaskMemoryRecord> findTop50ByUserIdOrderByUpdatedAtDesc(String userId);

    void deleteByUserId(String userId);
}
