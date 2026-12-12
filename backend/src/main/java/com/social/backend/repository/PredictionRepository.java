package com.social.backend.repository;

import com.social.backend.entity.Prediction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PredictionRepository extends JpaRepository<Prediction, Long> {
    Optional<Prediction> findByThreadsCommentId(String threadsCommentId);
    List<Prediction> findByThreadsPostId(String threadsPostId);
    long countByToxicityLabel(String toxicityLabel);
    long countByHateSpeechLabel(String hateSpeechLabel);
    long countBySentimentLabel(String sentimentLabel);

    interface PostPredictionSummary {
        String getPostId();
        Long getAnalyzedReplies();
        Long getToxicCount();
        Long getHateCount();
        Long getPositiveCount();
        Long getNegativeCount();
    }

    @Query("""
        SELECT p.threadsPostId AS postId,
               COUNT(p) AS analyzedReplies,
               SUM(CASE WHEN UPPER(p.toxicityLabel) = 'TOXIC' THEN 1 ELSE 0 END) AS toxicCount,
               SUM(CASE WHEN UPPER(p.hateSpeechLabel) = 'HATE' THEN 1 ELSE 0 END) AS hateCount,
               SUM(CASE WHEN UPPER(p.sentimentLabel) = 'POSITIVE' THEN 1 ELSE 0 END) AS positiveCount,
               SUM(CASE WHEN UPPER(p.sentimentLabel) = 'NEGATIVE' THEN 1 ELSE 0 END) AS negativeCount
        FROM Prediction p
        WHERE p.threadsPostId IN :postIds
        GROUP BY p.threadsPostId
    """)
    List<PostPredictionSummary> summarizeByPostIds(@Param("postIds") Collection<String> postIds);

    interface CommentPredictionTimeRow {
        String getCommentId();
        String getPostId();
        String getUsername();
        String getText();
        String getThreadsTimestamp();
        String getToxicityLabel();
        String getHateSpeechLabel();
        String getSentimentLabel();
    }

    @Query("""
        SELECT c.threadsCommentId AS commentId,
               c.threadsPostId AS postId,
               c.username AS username,
               c.text AS text,
               c.threadsTimestamp AS threadsTimestamp,
               p.toxicityLabel AS toxicityLabel,
               p.hateSpeechLabel AS hateSpeechLabel,
               p.sentimentLabel AS sentimentLabel
        FROM Prediction p
        JOIN Comment c ON c.threadsCommentId = p.threadsCommentId
        WHERE p.threadsPostId IN :postIds
    """)
    List<CommentPredictionTimeRow> findTimeRowsByPostIds(@Param("postIds") Collection<String> postIds);
}
