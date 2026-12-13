package com.social.backend.controller;

import com.social.backend.dto.AiDto;
import com.social.backend.service.PreCheckService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class PreCheckController {

    private final PreCheckService preCheckService;

    public PreCheckController(PreCheckService preCheckService) {
        this.preCheckService = preCheckService;
    }

    // --- Pre-post Check Endpoint ---
    @PostMapping("/api/analysis/pre-check")
    public ResponseEntity<AiDto.PreCheckResponse> preCheck(
            @RequestBody AiDto.PreCheckRequest request,
            HttpSession session
    ) {
        if (request == null || request.text() == null || request.text().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nội dung nháp không được để trống");
        }
        String userId = (String) session.getAttribute("threads_user_id");
        return ResponseEntity.ok(preCheckService.checkDraft(request.text(), request.targetType(), userId));
    }
}
