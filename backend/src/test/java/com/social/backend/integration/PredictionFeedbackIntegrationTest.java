package com.social.backend.integration;

import com.social.backend.entity.Comment;
import com.social.backend.entity.Prediction;
import com.social.backend.repository.PredictionFeedbackRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PredictionFeedbackIntegrationTest extends BaseIntegrationTest {

    private static final String FEEDBACK = """
            {
              "threadsCommentId": "feedback_comment",
              "threadsPostId": "feedback_post",
              "correctedToxicityLabel": " non-toxic ",
              "correctedHateSpeechLabel": "CLEAN",
              "correctedSentimentLabel": "NEUTRAL",
              "userNote": " review sample "
            }
            """;

    @Autowired
    private PredictionFeedbackRepository feedbackRepository;

    @BeforeEach
    void seedPrediction() {
        feedbackRepository.deleteAll();

        commentRepository.save(Comment.builder()
                .threadsCommentId("feedback_comment")
                .threadsPostId("feedback_post")
                .text("Fixture comment")
                .build());
        predictionRepository.save(Prediction.builder()
                .threadsCommentId("feedback_comment").threadsPostId("feedback_post")
                .toxicityLabel("TOXIC").hateSpeechLabel("OFFENSIVE").sentimentLabel("NEGATIVE")
                .build());
    }

    @Test
    void shouldSaveFeedbackAndShowItOnlyToTheReporter() throws Exception {
        MockHttpSession reporter = createUserSession("reporter", "");
        submitFeedback(reporter, FEEDBACK)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.commentText").value("Fixture comment"))
                .andExpect(jsonPath("$.aiToxicityLabel").value("TOXIC"))
                .andExpect(jsonPath("$.correctedToxicityLabel").value("NON-TOXIC"))
                .andExpect(jsonPath("$.userNote").value("review sample"));
        submitFeedback(reporter, FEEDBACK.replace("review sample", "updated sample"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/feedback/my").session(reporter).param("postId", "feedback_post"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].userNote").value("updated sample"));
        mockMvc.perform(get("/api/feedback/my").session(createUserSession("other_user", ""))
                        .param("postId", "feedback_post"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void shouldReviewAndExportOnlyApprovedFeedback() throws Exception {
        MockHttpSession reporter = createUserSession("reporter", "");
        MockHttpSession admin = new MockHttpSession();
        admin.setAttribute("admin_logged_in", true);
        admin.setAttribute("admin_username", "feedback_reviewer");
        String response = submitFeedback(reporter, FEEDBACK)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long id = jackson2Mapper.readTree(response).get("id").asLong();
        submitFeedback(createUserSession("another_reporter", ""), FEEDBACK)
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/admin/feedback/{id}/review", id)
                        .session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"APPROVED","correctedToxicityLabel":"NON-TOXIC",
                                 "correctedHateSpeechLabel":"CLEAN","correctedSentimentLabel":"POSITIVE"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewedBy").value("feedback_reviewer"))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.correctedSentimentLabel").value("POSITIVE"));
        submitFeedback(reporter, FEEDBACK).andExpect(status().isConflict());

        mockMvc.perform(get("/api/admin/feedback").session(admin)
                        .param("status", "approved").param("keyword", "fixture"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.summary.pending").value(1))
                .andExpect(jsonPath("$.summary.approved").value(1));
        mockMvc.perform(get("/api/admin/feedback/export").session(admin).param("format", "json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(id));
        mockMvc.perform(get("/api/admin/feedback/export").session(admin).param("task", "sentiment"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"Fixture comment\",\"POSITIVE\"\n")));
    }

    @Test
    void shouldRejectInvalidLabelsAndFeedbackMatchingPrediction() throws Exception {
        MockHttpSession reporter = createUserSession("reporter", "");
        submitFeedback(reporter, FEEDBACK.replace("NEUTRAL", "UNKNOWN"))
                .andExpect(status().isBadRequest());
        submitFeedback(reporter, FEEDBACK.replace(" non-toxic ", "TOXIC")
                        .replace("CLEAN", "OFFENSIVE").replace("NEUTRAL", "NEGATIVE"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/feedback/my").session(reporter).param("postId", "feedback_post"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    private ResultActions submitFeedback(MockHttpSession session, String body) throws Exception {
        return mockMvc.perform(post("/api/feedback").session(session)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
