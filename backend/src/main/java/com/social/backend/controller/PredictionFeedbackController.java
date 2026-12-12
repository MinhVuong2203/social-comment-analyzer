package com.social.backend.controller;

import com.social.backend.dto.FeedbackDto;
import com.social.backend.service.PredictionFeedbackService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/feedback")
@RequiredArgsConstructor
public class PredictionFeedbackController {

    private final PredictionFeedbackService feedbackService;

    @PostMapping
    public ResponseEntity<?> submitFeedback(
            @Valid @RequestBody FeedbackDto.SubmitRequest request,
            HttpSession session
    ) {
        String userId = session != null ? (String) session.getAttribute("threads_user_id") : null;
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập trước khi gửi phản hồi");
        }

        try {
            FeedbackDto.FeedbackResponse saved = feedbackService.submitFeedback(userId, request);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping("/my")
    public ResponseEntity<List<FeedbackDto.FeedbackResponse>> getMyFeedbacks(
            @RequestParam String postId,
            HttpSession session
    ) {
        String userId = session != null ? (String) session.getAttribute("threads_user_id") : null;
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập để xem phản hồi của bạn");
        }
        return ResponseEntity.ok(feedbackService.getMyFeedbacks(userId, postId));
    }
}
