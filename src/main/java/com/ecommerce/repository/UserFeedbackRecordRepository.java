package com.ecommerce.repository;

import com.ecommerce.entity.UserFeedbackRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserFeedbackRecordRepository extends JpaRepository<UserFeedbackRecord, Long> {

    List<UserFeedbackRecord> findTop20ByUserIdAndFeedbackTypeOrderByCreatedAtDesc(String userId, String feedbackType);
}
