package com.ecommerce.repository;

import com.ecommerce.entity.UserPreferenceFactRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserPreferenceFactRecordRepository extends JpaRepository<UserPreferenceFactRecord, Long> {

    List<UserPreferenceFactRecord> findTop20ByUserIdOrderByUpdatedAtDesc(String userId);

    List<UserPreferenceFactRecord> findTop50ByUserIdOrderByUpdatedAtDesc(String userId);

    Optional<UserPreferenceFactRecord> findByUserIdAndFactTypeAndFactKey(String userId, String factType, String factKey);

    void deleteByUserIdAndFactTypeAndFactKey(String userId, String factType, String factKey);

    void deleteByUserId(String userId);
}
