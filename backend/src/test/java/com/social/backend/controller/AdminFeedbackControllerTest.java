package com.social.backend.controller;

import com.social.backend.dto.FeedbackDto;
import com.social.backend.service.PredictionFeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminFeedbackControllerTest {

    @Mock
    private PredictionFeedbackService feedbackService;
    @Mock
    private HttpServletRequest request;
    private static final String INTERNAL_API_KEY = "feedback-test-internal-admin";

    @Spy
    private AdminAccess adminAccess = new AdminAccess(INTERNAL_API_KEY);

    private final MockHttpSession session = new MockHttpSession();

    @InjectMocks
    private AdminFeedbackController controller;

    @Test
    void getFeedbacks_requiresAdminAuth() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.getFeedbacks("ALL", null, request, session));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
    }

    @Test
    void getFeedbacks_succeedsWithAdminSession() {
        session.setAttribute("admin_logged_in", true);
        FeedbackDto.AdminFeedbackListResponse mockList = new FeedbackDto.AdminFeedbackListResponse(
                List.of(), Map.of("total", 0L, "pending", 0L, "approved", 0L, "rejected", 0L)
        );
        when(feedbackService.getAdminFeedbacks("PENDING", null)).thenReturn(mockList);

        ResponseEntity<FeedbackDto.AdminFeedbackListResponse> res =
                controller.getFeedbacks("PENDING", null, request, session);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertEquals(0L, res.getBody().summary().get("total"));
    }

    @Test
    void exportDataset_returnsCsvAttachment() {
        when(request.getHeader("X-Admin-Auth")).thenReturn(INTERNAL_API_KEY);
        when(feedbackService.exportApprovedCsv("sentiment")).thenReturn("text,label\n".getBytes());

        ResponseEntity<byte[]> res = controller.exportDataset("sentiment", "csv", request, session);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertTrue(res.getHeaders().getFirst("Content-Disposition").contains("phobert_sentiment_feedback.csv"));
    }
}
