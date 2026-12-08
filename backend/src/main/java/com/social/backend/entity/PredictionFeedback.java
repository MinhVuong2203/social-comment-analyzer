package com.social.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "prediction_feedbacks",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_feedback_comment_user", columnNames = {"threads_comment_id", "reporter_user_id"})
    },
    indexes = {
        @Index(name = "idx_fb_status", columnList = "status"),
        @Index(name = "idx_fb_post_user", columnList = "threads_post_id, reporter_user_id")
    }
)
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PredictionFeedback {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "threads_comment_id", nullable = false)
    private String threadsCommentId;

    @Column(name = "threads_post_id", nullable = false)
    private String threadsPostId;

    @Column(name = "reporter_user_id", nullable = false)
    private String reporterUserId;

    @Column(name = "comment_text", columnDefinition = "TEXT", nullable = false)
    private String commentText;

    @Column(name = "ai_toxicity_label")
    private String aiToxicityLabel;

    @Column(name = "ai_hate_speech_label")
    private String aiHateSpeechLabel;

    @Column(name = "ai_sentiment_label")
    private String aiSentimentLabel;

    @Column(name = "corrected_toxicity_label")
    private String correctedToxicityLabel;

    @Column(name = "corrected_hate_speech_label")
    private String correctedHateSpeechLabel;

    @Column(name = "corrected_sentiment_label")
    private String correctedSentimentLabel;

    @Column(name = "user_note", columnDefinition = "TEXT")
    private String userNote;

    @Column(name = "status", nullable = false)
    @Builder.Default
    private String status = STATUS_PENDING;

    @Column(name = "reviewed_by")
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
        if (status == null || status.isBlank()) {
            status = STATUS_PENDING;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
