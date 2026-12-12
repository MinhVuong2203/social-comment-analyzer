package com.social.backend.repository;

import com.social.backend.entity.PredictionFeedback;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PredictionFeedbackRepository extends JpaRepository<PredictionFeedback, Long> {

    Optional<PredictionFeedback> findByThreadsCommentIdAndReporterUserId(String threadsCommentId, String reporterUserId);

    List<PredictionFeedback> findByThreadsPostIdAndReporterUserId(String threadsPostId, String reporterUserId);

    List<PredictionFeedback> findAllByOrderByCreatedAtDesc();

    List<PredictionFeedback> findByStatusOrderByCreatedAtDesc(String status);

    long countByStatus(String status);
}
