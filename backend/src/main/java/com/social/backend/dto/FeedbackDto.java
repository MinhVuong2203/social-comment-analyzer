package com.social.backend.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public class FeedbackDto {

    public record SubmitRequest(
        @NotBlank(message = "threadsCommentId không được để trống")
        String threadsCommentId,
        @NotBlank(message = "threadsPostId không được để trống")
        String threadsPostId,
        String commentText,
        String aiToxicityLabel,
        String aiHateSpeechLabel,
        String aiSentimentLabel,
        @NotBlank(message = "Nhãn Toxicity đề xuất không được để trống")
        String correctedToxicityLabel,
        @NotBlank(message = "Nhãn Hate Speech đề xuất không được để trống")
        String correctedHateSpeechLabel,
        @NotBlank(message = "Nhãn Sentiment đề xuất không được để trống")
        String correctedSentimentLabel,
        String userNote
    ) {}

    public record ReviewRequest(
        @NotBlank(message = "Trạng thái duyệt không được để trống")
        String status,
        String correctedToxicityLabel,
        String correctedHateSpeechLabel,
        String correctedSentimentLabel
    ) {}

    public record FeedbackResponse(
        Long id,
        String threadsCommentId,
        String threadsPostId,
        String reporterUserId,
        String commentText,
        String aiToxicityLabel,
        String aiHateSpeechLabel,
        String aiSentimentLabel,
        String correctedToxicityLabel,
        String correctedHateSpeechLabel,
        String correctedSentimentLabel,
        String userNote,
        String status,
        String reviewedBy,
        LocalDateTime reviewedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
    ) {}

    public record AdminFeedbackListResponse(
        List<FeedbackResponse> items,
        Map<String, Long> summary
    ) {}
}
