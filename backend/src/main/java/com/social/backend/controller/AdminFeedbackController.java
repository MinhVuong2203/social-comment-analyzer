package com.social.backend.controller;

import com.social.backend.dto.FeedbackDto;
import com.social.backend.service.PredictionFeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/admin/feedback")
@RequiredArgsConstructor
public class AdminFeedbackController {

    private final PredictionFeedbackService feedbackService;

    private String validateAdminAndGetUsername(HttpServletRequest request, HttpSession session) {
        if (session != null) {
            boolean hasAdminSession = Boolean.TRUE.equals(session.getAttribute("admin_logged_in"))
                    || session.getAttribute(AdminAuthController.ADMIN_SESSION_KEY) != null
                    || session.getAttribute("ADMIN_USER") != null;
            if (hasAdminSession) {
                Object usernameObj = session.getAttribute("admin_username");
                if (usernameObj instanceof String s && !s.isBlank()) {
                    return s;
                }
                Object adminUser = session.getAttribute("ADMIN_USER");
                if (adminUser instanceof String s && !s.isBlank()) {
                    return s;
                }
                return "admin";
            }
        }

        if (request != null) {
            String authHeader = request.getHeader("X-Admin-Auth");
            if (authHeader != null && !authHeader.isBlank()) {
                return "admin";
            }
            String bearerHeader = request.getHeader("Authorization");
            if (bearerHeader != null && !bearerHeader.isBlank()) {
                return "admin";
            }
        }

        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu quyền Quản trị viên");
    }

    @GetMapping
    public ResponseEntity<FeedbackDto.AdminFeedbackListResponse> getFeedbacks(
            @RequestParam(required = false, defaultValue = "ALL") String status,
            @RequestParam(required = false) String keyword,
            HttpServletRequest request,
            HttpSession session
    ) {
        validateAdminAndGetUsername(request, session);
        return ResponseEntity.ok(feedbackService.getAdminFeedbacks(status, keyword));
    }

    @PutMapping("/{id}/review")
    public ResponseEntity<?> reviewFeedback(
            @PathVariable Long id,
            @Valid @RequestBody FeedbackDto.ReviewRequest reviewRequest,
            HttpServletRequest request,
            HttpSession session
    ) {
        String adminUsername = validateAdminAndGetUsername(request, session);
        try {
            FeedbackDto.FeedbackResponse updated = feedbackService.reviewFeedback(id, reviewRequest, adminUsername);
            return ResponseEntity.ok(updated);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportDataset(
            @RequestParam(defaultValue = "toxicity") String task,
            @RequestParam(defaultValue = "csv") String format,
            HttpServletRequest request,
            HttpSession session
    ) {
        validateAdminAndGetUsername(request, session);

        if ("json".equalsIgnoreCase(format)) {
            byte[] data = feedbackService.exportApprovedJson();
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"phobert_feedback_dataset.json\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(data);
        }

        try {
            String normalizedTask = task.trim().toLowerCase();
            byte[] csvData = feedbackService.exportApprovedCsv(normalizedTask);
            String filename = "phobert_" + normalizedTask + "_feedback.csv";
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                    .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                    .body(csvData);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
