package com.social.backend.controller;

import com.social.backend.dto.FeedbackDto;
import com.social.backend.service.PredictionFeedbackService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PredictionFeedbackControllerTest {

    @Mock
    private PredictionFeedbackService feedbackService;
    @Mock
    private HttpSession session;

    @InjectMocks
    private PredictionFeedbackController controller;

    @Test
    void submitFeedback_requiresLogin() {
        when(session.getAttribute("threads_user_id")).thenReturn(null);
        FeedbackDto.SubmitRequest req = new FeedbackDto.SubmitRequest(
                "c1", "p1", "text", "TOXIC", "CLEAN", "NEGATIVE",
                "NON-TOXIC", "CLEAN", "POSITIVE", null
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.submitFeedback(req, session));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
    }

    @Test
    void submitFeedback_returnsOkWhenLoggedIn() {
        when(session.getAttribute("threads_user_id")).thenReturn("user123");
        FeedbackDto.FeedbackResponse mockResp = new FeedbackDto.FeedbackResponse(
                1L, "c1", "p1", "user123", "text",
                "TOXIC", "CLEAN", "NEGATIVE",
                "NON-TOXIC", "CLEAN", "POSITIVE",
                null, "PENDING", null, null, null, null
        );
        when(feedbackService.submitFeedback(eq("user123"), any())).thenReturn(mockResp);

        FeedbackDto.SubmitRequest req = new FeedbackDto.SubmitRequest(
                "c1", "p1", "text", "TOXIC", "CLEAN", "NEGATIVE",
                "NON-TOXIC", "CLEAN", "POSITIVE", null
        );

        ResponseEntity<?> res = controller.submitFeedback(req, session);
        assertEquals(HttpStatus.OK, res.getStatusCode());
    }

    @Test
    void getMyFeedbacks_returnsListForLoggedInUser() {
        when(session.getAttribute("threads_user_id")).thenReturn("user123");
        when(feedbackService.getMyFeedbacks("user123", "p1")).thenReturn(List.of());

        ResponseEntity<List<FeedbackDto.FeedbackResponse>> res = controller.getMyFeedbacks("p1", session);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
    }
}
