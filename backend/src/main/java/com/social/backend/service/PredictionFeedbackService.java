package com.social.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.social.backend.dto.FeedbackDto;
import com.social.backend.entity.Comment;
import com.social.backend.entity.Prediction;
import com.social.backend.entity.PredictionFeedback;
import com.social.backend.repository.CommentRepository;
import com.social.backend.repository.PredictionFeedbackRepository;
import com.social.backend.repository.PredictionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PredictionFeedbackService {

    private static final Set<String> TOXICITY_LABELS = Set.of("NON-TOXIC", "TOXIC");
    private static final Set<String> HATE_SPEECH_LABELS = Set.of("CLEAN", "OFFENSIVE", "HATE");
    private static final Set<String> SENTIMENT_LABELS = Set.of("NEGATIVE", "NEUTRAL", "POSITIVE");

    private final PredictionFeedbackRepository feedbackRepository;
    private final CommentRepository commentRepository;
    private final PredictionRepository predictionRepository;
    private final AdminAuditLogService auditLogService;

    @Transactional
    public FeedbackDto.FeedbackResponse submitFeedback(String reporterUserId, FeedbackDto.SubmitRequest req) {
        if (reporterUserId == null || reporterUserId.isBlank()) {
            throw new IllegalArgumentException("Không xác định được tài khoản người dùng");
        }

        String correctedTox = normalizeAndValidate(req.correctedToxicityLabel(), TOXICITY_LABELS, "Toxicity");
        String correctedHate = normalizeAndValidate(req.correctedHateSpeechLabel(), HATE_SPEECH_LABELS, "Hate Speech");
        String correctedSent = normalizeAndValidate(req.correctedSentimentLabel(), SENTIMENT_LABELS, "Sentiment");

        Optional<Comment> commentOpt = commentRepository.findByThreadsCommentId(req.threadsCommentId());
        Optional<Prediction> predictionOpt = predictionRepository.findByThreadsCommentId(req.threadsCommentId());

        String commentText = (req.commentText() != null && !req.commentText().isBlank())
                ? req.commentText().trim()
                : commentOpt.map(Comment::getText).orElse("");

        if (commentText.isBlank()) {
            throw new IllegalArgumentException("Không tìm thấy nội dung bình luận để lưu phản hồi");
        }

        String aiTox = firstNonBlank(
                normalizeOptional(req.aiToxicityLabel()),
                predictionOpt.map(Prediction::getToxicityLabel).map(this::normalizeOptional).orElse(null)
        );
        String aiHate = firstNonBlank(
                normalizeOptional(req.aiHateSpeechLabel()),
                predictionOpt.map(Prediction::getHateSpeechLabel).map(this::normalizeOptional).orElse(null)
        );
        String aiSent = firstNonBlank(
                normalizeOptional(req.aiSentimentLabel()),
                predictionOpt.map(Prediction::getSentimentLabel).map(this::normalizeOptional).orElse(null)
        );

        if (aiTox != null && aiHate != null && aiSent != null
                && aiTox.equals(correctedTox)
                && aiHate.equals(correctedHate)
                && aiSent.equals(correctedSent)) {
            throw new IllegalArgumentException("Vui lòng chọn ít nhất một nhãn khác với dự đoán hiện tại của AI");
        }

        String note = req.userNote() != null ? req.userNote().trim() : null;
        if (note != null && note.isEmpty()) {
            note = null;
        }

        Optional<PredictionFeedback> existingOpt = feedbackRepository
                .findByThreadsCommentIdAndReporterUserId(req.threadsCommentId(), reporterUserId);

        PredictionFeedback entity;
        if (existingOpt.isPresent()) {
            entity = existingOpt.get();
            if (PredictionFeedback.STATUS_APPROVED.equals(entity.getStatus())) {
                throw new IllegalStateException("Phản hồi này đã được quản trị viên duyệt vào dataset, không thể chỉnh sửa");
            }
            entity.setCommentText(commentText);
            entity.setCorrectedToxicityLabel(correctedTox);
            entity.setCorrectedHateSpeechLabel(correctedHate);
            entity.setCorrectedSentimentLabel(correctedSent);
            entity.setUserNote(note);
            entity.setStatus(PredictionFeedback.STATUS_PENDING);
            entity.setReviewedBy(null);
            entity.setReviewedAt(null);
        } else {
            entity = PredictionFeedback.builder()
                    .threadsCommentId(req.threadsCommentId())
                    .threadsPostId(req.threadsPostId())
                    .reporterUserId(reporterUserId)
                    .commentText(commentText)
                    .aiToxicityLabel(aiTox)
                    .aiHateSpeechLabel(aiHate)
                    .aiSentimentLabel(aiSent)
                    .correctedToxicityLabel(correctedTox)
                    .correctedHateSpeechLabel(correctedHate)
                    .correctedSentimentLabel(correctedSent)
                    .userNote(note)
                    .status(PredictionFeedback.STATUS_PENDING)
                    .build();
        }

        return toResponse(feedbackRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public List<FeedbackDto.FeedbackResponse> getMyFeedbacks(String reporterUserId, String postId) {
        if (reporterUserId == null || reporterUserId.isBlank() || postId == null || postId.isBlank()) {
            return List.of();
        }
        return feedbackRepository.findByThreadsPostIdAndReporterUserId(postId, reporterUserId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public FeedbackDto.AdminFeedbackListResponse getAdminFeedbacks(String status, String keyword) {
        List<PredictionFeedback> rawList;
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            rawList = feedbackRepository.findByStatusOrderByCreatedAtDesc(status.trim().toUpperCase(Locale.ROOT));
        } else {
            rawList = feedbackRepository.findAllByOrderByCreatedAtDesc();
        }

        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";
        List<FeedbackDto.FeedbackResponse> items = rawList.stream()
                .filter(fb -> kw.isEmpty()
                        || containsIgnoreCase(fb.getCommentText(), kw)
                        || containsIgnoreCase(fb.getThreadsCommentId(), kw)
                        || containsIgnoreCase(fb.getUserNote(), kw)
                        || containsIgnoreCase(fb.getReporterUserId(), kw))
                .map(this::toResponse)
                .toList();

        long pending = feedbackRepository.countByStatus(PredictionFeedback.STATUS_PENDING);
        long approved = feedbackRepository.countByStatus(PredictionFeedback.STATUS_APPROVED);
        long rejected = feedbackRepository.countByStatus(PredictionFeedback.STATUS_REJECTED);

        Map<String, Long> summary = new LinkedHashMap<>();
        summary.put("total", pending + approved + rejected);
        summary.put("pending", pending);
        summary.put("approved", approved);
        summary.put("rejected", rejected);

        return new FeedbackDto.AdminFeedbackListResponse(items, summary);
    }

    @Transactional
    public FeedbackDto.FeedbackResponse reviewFeedback(Long id, FeedbackDto.ReviewRequest req, String adminUsername) {
        PredictionFeedback entity = feedbackRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy phản hồi #" + id));

        String targetStatus = req.status() != null ? req.status().trim().toUpperCase(Locale.ROOT) : "";
        if (!PredictionFeedback.STATUS_APPROVED.equals(targetStatus)
                && !PredictionFeedback.STATUS_REJECTED.equals(targetStatus)) {
            throw new IllegalArgumentException("Trạng thái duyệt chỉ chấp nhận APPROVED hoặc REJECTED");
        }

        if (PredictionFeedback.STATUS_APPROVED.equals(targetStatus)) {
            if (req.correctedToxicityLabel() != null && !req.correctedToxicityLabel().isBlank()) {
                entity.setCorrectedToxicityLabel(normalizeAndValidate(req.correctedToxicityLabel(), TOXICITY_LABELS, "Toxicity"));
            }
            if (req.correctedHateSpeechLabel() != null && !req.correctedHateSpeechLabel().isBlank()) {
                entity.setCorrectedHateSpeechLabel(normalizeAndValidate(req.correctedHateSpeechLabel(), HATE_SPEECH_LABELS, "Hate Speech"));
            }
            if (req.correctedSentimentLabel() != null && !req.correctedSentimentLabel().isBlank()) {
                entity.setCorrectedSentimentLabel(normalizeAndValidate(req.correctedSentimentLabel(), SENTIMENT_LABELS, "Sentiment"));
            }
        }

        entity.setStatus(targetStatus);
        entity.setReviewedBy(adminUsername != null && !adminUsername.isBlank() ? adminUsername : "admin");
        entity.setReviewedAt(LocalDateTime.now());

        PredictionFeedback saved = feedbackRepository.save(entity);

        String action = PredictionFeedback.STATUS_APPROVED.equals(targetStatus)
                ? "APPROVE_AI_FEEDBACK"
                : "REJECT_AI_FEEDBACK";
        auditLogService.log(
                saved.getReviewedBy(),
                action,
                "PREDICTION_FEEDBACK",
                String.valueOf(saved.getId()),
                String.format("%s phản hồi #%d cho comment %s",
                        PredictionFeedback.STATUS_APPROVED.equals(targetStatus) ? "Duyệt" : "Từ chối",
                        saved.getId(),
                        saved.getThreadsCommentId())
        );

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public byte[] exportApprovedCsv(String task) {
        String normalizedTask = task != null ? task.trim().toLowerCase(Locale.ROOT) : "";
        if (!Set.of("toxicity", "hate_speech", "sentiment").contains(normalizedTask)) {
            throw new IllegalArgumentException("Task export CSV phải là toxicity, hate_speech hoặc sentiment");
        }

        List<PredictionFeedback> approvedList = feedbackRepository
                .findByStatusOrderByCreatedAtDesc(PredictionFeedback.STATUS_APPROVED);

        StringBuilder csv = new StringBuilder();
        csv.append('\uFEFF'); // UTF-8 BOM for Excel/Colab compatibility
        csv.append("text,label\n");

        for (PredictionFeedback fb : approvedList) {
            String label = switch (normalizedTask) {
                case "toxicity" -> fb.getCorrectedToxicityLabel();
                case "hate_speech" -> fb.getCorrectedHateSpeechLabel();
                case "sentiment" -> fb.getCorrectedSentimentLabel();
                default -> null;
            };
            if (label == null || label.isBlank() || fb.getCommentText() == null) {
                continue;
            }
            csv.append(escapeCsv(fb.getCommentText()))
               .append(',')
               .append(escapeCsv(label))
               .append('\n');
        }

        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Transactional(readOnly = true)
    public byte[] exportApprovedJson() {
        List<FeedbackDto.FeedbackResponse> approvedList = feedbackRepository
                .findByStatusOrderByCreatedAtDesc(PredictionFeedback.STATUS_APPROVED)
                .stream()
                .map(this::toResponse)
                .toList();

        try {
            ObjectMapper mapper = new ObjectMapper();
            mapper.registerModule(new JavaTimeModule());
            mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
            return mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(approvedList);
        } catch (Exception e) {
            throw new RuntimeException("Lỗi khi xuất dataset JSON: " + e.getMessage(), e);
        }
    }

    private String normalizeAndValidate(String value, Set<String> allowed, String taskName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Nhãn " + taskName + " không được để trống");
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new IllegalArgumentException("Nhãn " + taskName + " không hợp lệ: " + value);
        }
        return normalized;
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private String firstNonBlank(String primary, String fallback) {
        return (primary != null && !primary.isBlank()) ? primary : fallback;
    }

    private boolean containsIgnoreCase(String source, String lowerKeyword) {
        return source != null && source.toLowerCase(Locale.ROOT).contains(lowerKeyword);
    }

    private String escapeCsv(String value) {
        if (value == null) {
            return "\"\"";
        }
        String sanitized = value.replace("\r\n", " ").replace("\n", " ").replace("\r", " ");
        if (!sanitized.isEmpty()) {
            char first = sanitized.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t') {
                sanitized = "'" + sanitized;
            }
        }
        return "\"" + sanitized.replace("\"", "\"\"") + "\"";
    }

    private FeedbackDto.FeedbackResponse toResponse(PredictionFeedback fb) {
        return new FeedbackDto.FeedbackResponse(
                fb.getId(),
                fb.getThreadsCommentId(),
                fb.getThreadsPostId(),
                fb.getReporterUserId(),
                fb.getCommentText(),
                fb.getAiToxicityLabel(),
                fb.getAiHateSpeechLabel(),
                fb.getAiSentimentLabel(),
                fb.getCorrectedToxicityLabel(),
                fb.getCorrectedHateSpeechLabel(),
                fb.getCorrectedSentimentLabel(),
                fb.getUserNote(),
                fb.getStatus(),
                fb.getReviewedBy(),
                fb.getReviewedAt(),
                fb.getCreatedAt(),
                fb.getUpdatedAt()
        );
    }
}
