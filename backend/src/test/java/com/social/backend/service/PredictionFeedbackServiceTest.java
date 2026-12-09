package com.social.backend.service;

import com.social.backend.dto.FeedbackDto;
import com.social.backend.entity.Comment;
import com.social.backend.entity.Prediction;
import com.social.backend.entity.PredictionFeedback;
import com.social.backend.repository.CommentRepository;
import com.social.backend.repository.PredictionFeedbackRepository;
import com.social.backend.repository.PredictionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PredictionFeedbackServiceTest {

    @Mock
    private PredictionFeedbackRepository feedbackRepository;
    @Mock
    private CommentRepository commentRepository;
    @Mock
    private PredictionRepository predictionRepository;
    @Mock
    private AdminAuditLogService auditLogService;

    @InjectMocks
    private PredictionFeedbackService feedbackService;

    @Test
    void submitFeedback_createsNewPendingRecord() {
        FeedbackDto.SubmitRequest req = new FeedbackDto.SubmitRequest(
                "c1", "p1", "bình luận vui thôi",
                "TOXIC", "OFFENSIVE", "NEGATIVE",
                "NON-TOXIC", "CLEAN", "POSITIVE",
                "Câu đùa thôi"
        );

        when(commentRepository.findByThreadsCommentId("c1")).thenReturn(Optional.empty());
        when(predictionRepository.findByThreadsCommentId("c1")).thenReturn(Optional.empty());
        when(feedbackRepository.findByThreadsCommentIdAndReporterUserId("c1", "u1")).thenReturn(Optional.empty());
        when(feedbackRepository.save(any(PredictionFeedback.class))).thenAnswer(inv -> {
            PredictionFeedback fb = inv.getArgument(0);
            fb.setId(10L);
            return fb;
        });

        FeedbackDto.FeedbackResponse res = feedbackService.submitFeedback("u1", req);

        assertEquals(10L, res.id());
        assertEquals("PENDING", res.status());
        assertEquals("NON-TOXIC", res.correctedToxicityLabel());
        assertEquals("CLEAN", res.correctedHateSpeechLabel());
        assertEquals("POSITIVE", res.correctedSentimentLabel());
    }

    @Test
    void submitFeedback_updatesExistingPendingRecord() {
        PredictionFeedback existing = PredictionFeedback.builder()
                .id(5L)
                .threadsCommentId("c1")
                .threadsPostId("p1")
                .reporterUserId("u1")
                .commentText("old")
                .aiToxicityLabel("TOXIC")
                .aiHateSpeechLabel("CLEAN")
                .aiSentimentLabel("NEGATIVE")
                .correctedToxicityLabel("NON-TOXIC")
                .correctedHateSpeechLabel("CLEAN")
                .correctedSentimentLabel("NEUTRAL")
                .status(PredictionFeedback.STATUS_PENDING)
                .build();

        when(commentRepository.findByThreadsCommentId("c1")).thenReturn(Optional.of(Comment.builder().text("text db").build()));
        when(predictionRepository.findByThreadsCommentId("c1")).thenReturn(Optional.of(Prediction.builder().build()));
        when(feedbackRepository.findByThreadsCommentIdAndReporterUserId("c1", "u1")).thenReturn(Optional.of(existing));
        when(feedbackRepository.save(any(PredictionFeedback.class))).thenAnswer(inv -> inv.getArgument(0));

        FeedbackDto.SubmitRequest req = new FeedbackDto.SubmitRequest(
                "c1", "p1", "updated text",
                "TOXIC", "CLEAN", "NEGATIVE",
                "NON-TOXIC", "CLEAN", "POSITIVE",
                "Sửa lại thành tích cực"
        );

        FeedbackDto.FeedbackResponse res = feedbackService.submitFeedback("u1", req);
        assertEquals(5L, res.id());
        assertEquals("POSITIVE", res.correctedSentimentLabel());
        assertEquals("updated text", res.commentText());
    }

    @Test
    void submitFeedback_allowsResubmittingRejectedRecord() {
        PredictionFeedback existing = PredictionFeedback.builder()
                .id(6L)
                .threadsCommentId("c1")
                .threadsPostId("p1")
                .reporterUserId("u1")
                .commentText("text")
                .aiToxicityLabel("TOXIC")
                .aiHateSpeechLabel("CLEAN")
                .aiSentimentLabel("NEGATIVE")
                .correctedToxicityLabel("NON-TOXIC")
                .correctedHateSpeechLabel("CLEAN")
                .correctedSentimentLabel("NEUTRAL")
                .status(PredictionFeedback.STATUS_REJECTED)
                .reviewedBy("admin")
                .build();

        when(commentRepository.findByThreadsCommentId("c1")).thenReturn(Optional.empty());
        when(predictionRepository.findByThreadsCommentId("c1")).thenReturn(Optional.empty());
        when(feedbackRepository.findByThreadsCommentIdAndReporterUserId("c1", "u1")).thenReturn(Optional.of(existing));
        when(feedbackRepository.save(any(PredictionFeedback.class))).thenAnswer(inv -> inv.getArgument(0));

        FeedbackDto.SubmitRequest req = new FeedbackDto.SubmitRequest(
                "c1", "p1", "text",
                "TOXIC", "CLEAN", "NEGATIVE",
                "NON-TOXIC", "CLEAN", "POSITIVE",
                "Gửi lại nhãn đúng"
        );

        FeedbackDto.FeedbackResponse res = feedbackService.submitFeedback("u1", req);
        assertEquals("PENDING", res.status());
        assertNull(res.reviewedBy());
        assertEquals("POSITIVE", res.correctedSentimentLabel());
    }

    @Test
    void submitFeedback_rejectsEditingAlreadyReviewedRecord() {
        PredictionFeedback existing = PredictionFeedback.builder()
                .id(5L)
                .status(PredictionFeedback.STATUS_APPROVED)
                .build();
        when(commentRepository.findByThreadsCommentId("c1")).thenReturn(Optional.empty());
        when(predictionRepository.findByThreadsCommentId("c1")).thenReturn(Optional.empty());
        when(feedbackRepository.findByThreadsCommentIdAndReporterUserId("c1", "u1")).thenReturn(Optional.of(existing));

        FeedbackDto.SubmitRequest req = new FeedbackDto.SubmitRequest(
                "c1", "p1", "text",
                "TOXIC", "CLEAN", "NEGATIVE",
                "NON-TOXIC", "CLEAN", "POSITIVE",
                null
        );

        assertThrows(IllegalStateException.class, () -> feedbackService.submitFeedback("u1", req));
    }

    @Test
    void submitFeedback_rejectsWhenNoLabelChanged() {
        when(commentRepository.findByThreadsCommentId("c1")).thenReturn(Optional.empty());
        when(predictionRepository.findByThreadsCommentId("c1")).thenReturn(Optional.empty());

        FeedbackDto.SubmitRequest req = new FeedbackDto.SubmitRequest(
                "c1", "p1", "text",
                "TOXIC", "CLEAN", "NEGATIVE",
                "TOXIC", "CLEAN", "NEGATIVE",
                null
        );

        assertThrows(IllegalArgumentException.class, () -> feedbackService.submitFeedback("u1", req));
    }

    @Test
    void reviewFeedback_approvesAndLogsAudit() {
        PredictionFeedback existing = PredictionFeedback.builder()
                .id(7L)
                .threadsCommentId("c7")
                .correctedToxicityLabel("NON-TOXIC")
                .correctedHateSpeechLabel("CLEAN")
                .correctedSentimentLabel("NEUTRAL")
                .status(PredictionFeedback.STATUS_PENDING)
                .build();
        when(feedbackRepository.findById(7L)).thenReturn(Optional.of(existing));
        when(feedbackRepository.save(any(PredictionFeedback.class))).thenAnswer(inv -> inv.getArgument(0));

        FeedbackDto.ReviewRequest req = new FeedbackDto.ReviewRequest("APPROVED", "NON-TOXIC", "CLEAN", "POSITIVE");
        FeedbackDto.FeedbackResponse res = feedbackService.reviewFeedback(7L, req, "superadmin");

        assertEquals("APPROVED", res.status());
        assertEquals("POSITIVE", res.correctedSentimentLabel());
        assertEquals("superadmin", res.reviewedBy());
        verify(auditLogService).log(eq("superadmin"), eq("APPROVE_AI_FEEDBACK"), eq("PREDICTION_FEEDBACK"), eq("7"), any());
    }

    @Test
    void exportApprovedCsv_escapesFormulaAndFormatsRows() {
        PredictionFeedback fb = PredictionFeedback.builder()
                .id(1L)
                .commentText("=SUM(A1), \"hello\"")
                .correctedToxicityLabel("NON-TOXIC")
                .status(PredictionFeedback.STATUS_APPROVED)
                .build();
        when(feedbackRepository.findByStatusOrderByCreatedAtDesc(PredictionFeedback.STATUS_APPROVED))
                .thenReturn(List.of(fb));

        byte[] bytes = feedbackService.exportApprovedCsv("toxicity");
        String content = new String(bytes, StandardCharsets.UTF_8);

        assertTrue(content.startsWith("\uFEFFtext,label\n"));
        assertTrue(content.contains("\"'=SUM(A1), \"\"hello\"\"\",\"NON-TOXIC\""));
    }
}
