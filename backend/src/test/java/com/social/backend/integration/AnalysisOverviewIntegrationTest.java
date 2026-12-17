package com.social.backend.integration;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.social.backend.entity.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration Test Luồng C: Đồng bộ Post, Phân tích AI PhoBERT, Transaction Rollback, Quota & Overview DB.
 */
@DisplayName("Integration Test - Analysis & Overview Flow (Luồng C)")
class AnalysisOverviewIntegrationTest extends BaseIntegrationTest {

    @Test
    void shouldReadOwnedPostAndUseSavedRepliesWhenThreadsBecomesUnavailable() throws Exception {
        postRepository.save(Post.builder().threadsUserId("reply_owner").threadsPostId("reply_post")
                .text("Post fixture").analyzed(true).build());
        predictionRepository.save(Prediction.builder().threadsPostId("reply_post").threadsCommentId("child_reply")
                .toxicityLabel("NON-TOXIC").sentimentLabel("POSITIVE").hateSpeechLabel("CLEAN").build());
        MockHttpSession session = createUserSession("reply_owner", "fixture_access_token");
        String conversation = "/v1.0/reply_post/conversation";
        wireMockServer.stubFor(WireMock.get(urlPathEqualTo(conversation))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"data":[
                                  {"id":"parent_reply","text":"Parent","replied_to":{"id":"reply_post"}},
                                  {"id":"child_reply","text":"Child","replied_to":{"id":"parent_reply"}}
                                ]}
                                """)));

        mockMvc.perform(get("/api/posts/reply_post").session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("reply_post"));
        mockMvc.perform(get("/api/posts/reply_post/comments").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.comments[?(@.id == 'child_reply')].parentId", contains("parent_reply")));
        assertTrue(commentRepository.findByThreadsCommentId("child_reply").orElseThrow().getIsReply());

        wireMockServer.resetAll();
        wireMockServer.stubFor(WireMock.get(urlPathEqualTo(conversation)).willReturn(aResponse().withStatus(503)));
        mockMvc.perform(get("/api/posts/reply_post/comments").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.comments[?(@.id == 'child_reply')].sentiment.label", contains("POSITIVE")));
        mockMvc.perform(get("/api/posts/absent_post").session(session)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/posts")).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRefreshExistingCommentThroughThreadsRepliesFallback() throws Exception {
        postRepository.save(Post.builder().threadsUserId("refresh_owner").threadsPostId("refresh_post")
                .text("Refresh fixture").build());
        commentRepository.save(Comment.builder().threadsPostId("refresh_post")
                .threadsCommentId("refresh_reply").text("Original reply").build());
        wireMockServer.stubFor(WireMock.get(urlPathEqualTo("/v1.0/refresh_post/conversation"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody("{}")));
        wireMockServer.stubFor(WireMock.get(urlPathEqualTo("/refresh_post/replies"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody("""
                        {"data":[{"id":"refresh_reply","text":"Updated reply","replied_to":"refresh_post",
                                  "profile_picture_url":"https://example.com/fixture.png"}]}
                        """)));

        mockMvc.perform(get("/api/posts/refresh_post/comments")
                        .session(createUserSession("refresh_owner", "fixture_access_token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.comments[0].text").value("Updated reply"))
                .andExpect(jsonPath("$.comments[0].isReply").value(false));
        assertEquals("https://example.com/fixture.png", commentRepository.findByThreadsCommentId("refresh_reply")
                .orElseThrow().getProfilePictureUrl());
    }

    @Test
    void shouldForwardDirectAiRequestsAndValidateTheirInput() throws Exception {
        String predictUrl = "/api/analysis/predict";
        String batchUrl = "/api/analysis/batch";
        String explainUrl = "/api/analysis/explain";
        wireMockServer.stubFor(WireMock.post(urlEqualTo("/predict"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody("{\"text\":\"fixture draft\",\"processed_text\":\"fixture draft\"}")));
        wireMockServer.stubFor(WireMock.post(urlEqualTo("/predict/batch"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody("{\"total\":1,\"predictions\":[{\"id\":\"c1\",\"text\":\"fixture draft\"}]}")));
        wireMockServer.stubFor(WireMock.post(urlEqualTo("/explain"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody("{\"text\":\"fixture draft\",\"method\":\"fixture explanation\"}")));
        commentRepository.save(Comment.builder().threadsCommentId("explain_comment")
                .threadsPostId("explain_post").text("fixture draft").build());

        mockMvc.perform(post(predictUrl).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"fixture draft\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.processed_text").value("fixture draft"));
        mockMvc.perform(post(batchUrl).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comments\":[{\"id\":\"c1\",\"text\":\"fixture draft\"}]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.predictions[0].id").value("c1"));
        mockMvc.perform(post(explainUrl).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"fixture draft\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.method").value("fixture explanation"));
        mockMvc.perform(get("/api/comments/explain_comment/explain"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.text").value("fixture draft"));
        mockMvc.perform(get("/api/comments/nonexistent/explain")).andExpect(status().isNotFound());
        for (String url : new String[] {predictUrl, batchUrl, explainUrl}) {
            mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void shouldReportRemainingQuotaAndRequireALoggedInUser() throws Exception {
        userRepository.save(User.builder().threadsUserId("quota_status_user").username("quota_status_user").build());
        mockMvc.perform(get("/api/user/limit-status").session(createUserSession("quota_status_user", "")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isVipOrAdmin").value(false))
                .andExpect(jsonPath("$.usedAnalysis").value(0))
                .andExpect(jsonPath("$.usedExports").value(0));
        mockMvc.perform(get("/api/user/limit-status")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/analysis/history")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/overview")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/posts/fixture_post/analyze")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("IT-ANL-001: GET /api/posts đồng bộ bài viết từ Threads API vào bảng posts")
    void shouldSyncPostsFromThreadsApiToDatabase() throws Exception {
        wireMockServer.stubFor(WireMock.get(urlPathEqualTo("/me/threads"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "data": [
                                        {
                                            "id": "post_101",
                                            "text": "Bài viết đầu tiên trên Threads",
                                            "media_type": "TEXT_POST",
                                            "permalink": "https://threads.net/p/101",
                                            "timestamp": "2026-12-10T10:00:00+0000"
                                        },
                                        {
                                            "id": "post_102",
                                            "text": "Review sản phẩm công nghệ",
                                            "media_type": "TEXT_POST",
                                            "permalink": "https://threads.net/p/102",
                                            "timestamp": "2026-12-11T08:00:00+0000"
                                        }
                                    ]
                                }
                                """)));

        MockHttpSession session = createUserSession("u_anl_001", "tok_001");

        mockMvc.perform(get("/api/posts").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value("post_101"));

        assertEquals(2, postRepository.findByThreadsUserIdOrderByCreatedAtDesc("u_anl_001").size());
    }

    @Test
    @DisplayName("IT-ANL-002: GET /api/posts fallback đọc dữ liệu từ DB khi Threads API lỗi")
    void shouldFallbackToDatabaseWhenThreadsApiFails() throws Exception {
        postRepository.save(Post.builder()
                .threadsPostId("post_db_1")
                .threadsUserId("u_anl_002")
                .text("Bài viết đã lưu sẵn trong DB")
                .mediaType("TEXT_POST")
                .analyzed(true)
                .totalReplies(5)
                .build());

        wireMockServer.stubFor(WireMock.get(urlPathEqualTo("/me/threads"))
                .willReturn(aResponse().withStatus(500).withBody("Internal Error")));

        MockHttpSession session = createUserSession("u_anl_002", "tok_002");

        mockMvc.perform(get("/api/posts").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value("post_db_1"))
                .andExpect(jsonPath("$[0].analyzed").value(true));
    }

    @Test
    @DisplayName("IT-ANL-003: POST /api/posts/{id}/analyze lưu đủ Comment cha-con, Prediction, AnalysisResult và cập nhật Post")
    void shouldAnalyzePostEndToEndAndPersistAllTables() throws Exception {
        User user = userRepository.save(User.builder()
                .threadsUserId("u_anl_003")
                .username("tester")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        postRepository.save(Post.builder()
                .threadsPostId("post_analyze_1")
                .threadsUserId(user.getThreadsUserId())
                .text("Thử nghiệm phân tích AI")
                .analyzed(false)
                .totalReplies(0)
                .build());

        wireMockServer.stubFor(WireMock.get(urlPathEqualTo("/v1.0/post_analyze_1/conversation"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "data": [
                                        {
                                            "id": "cmt_parent_1",
                                            "username": "user_a",
                                            "text": "Sản phẩm rất tuyệt vời",
                                            "timestamp": "2026-12-11T09:00:00+0000"
                                        },
                                        {
                                            "id": "cmt_reply_1",
                                            "username": "user_b",
                                            "text": "Đồ lừa đảo tệ hại",
                                            "timestamp": "2026-12-11T09:05:00+0000",
                                            "is_reply": true,
                                            "replied_to": {"id": "cmt_parent_1"}
                                        }
                                    ]
                                }
                                """)));

        wireMockServer.stubFor(WireMock.post(urlEqualTo("/predict/batch"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "total": 2,
                                    "predictions": [
                                        {
                                            "id": "cmt_parent_1",
                                            "text": "Sản phẩm rất tuyệt vời",
                                            "processed_text": "sản_phẩm rất tuyệt_vời",
                                            "toxicity": {"label_id": 0, "label": "NON-TOXIC", "confidence": 0.99, "probabilities": {"NON-TOXIC": 0.99, "TOXIC": 0.01}},
                                            "hate_speech": {"label_id": 0, "label": "CLEAN", "confidence": 0.98, "probabilities": {"CLEAN": 0.98, "OFFENSIVE": 0.01, "HATE": 0.01}},
                                            "sentiment": {"label_id": 2, "label": "POSITIVE", "confidence": 0.99, "probabilities": {"POSITIVE": 0.99, "NEUTRAL": 0.01, "NEGATIVE": 0.0}}
                                        },
                                        {
                                            "id": "cmt_reply_1",
                                            "text": "Đồ lừa đảo tệ hại",
                                            "processed_text": "đồ lừa_đảo tệ_hại",
                                            "toxicity": {"label_id": 1, "label": "TOXIC", "confidence": 0.96, "probabilities": {"NON-TOXIC": 0.04, "TOXIC": 0.96}},
                                            "hate_speech": {"label_id": 1, "label": "OFFENSIVE", "confidence": 0.91, "probabilities": {"CLEAN": 0.05, "OFFENSIVE": 0.91, "HATE": 0.04}},
                                            "sentiment": {"label_id": 0, "label": "NEGATIVE", "confidence": 0.97, "probabilities": {"POSITIVE": 0.01, "NEUTRAL": 0.02, "NEGATIVE": 0.97}}
                                        }
                                    ]
                                }
                                """)));

        MockHttpSession session = createUserSession("u_anl_003", "tok_003");

        mockMvc.perform(post("/api/posts/post_analyze_1/analyze").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value("post_analyze_1"))
                .andExpect(jsonPath("$.totalComments").value(2))
                .andExpect(jsonPath("$.toxicity.TOXIC").value(1))
                .andExpect(jsonPath("$.toxicity.NON-TOXIC").value(1))
                .andExpect(jsonPath("$.sentiment.POSITIVE").value(1))
                .andExpect(jsonPath("$.sentiment.NEGATIVE").value(1));

        Post updatedPost = postRepository.findByThreadsPostId("post_analyze_1").orElseThrow();
        assertTrue(updatedPost.getAnalyzed());
        assertEquals(2, updatedPost.getTotalReplies());

        Comment childComment = commentRepository.findByThreadsCommentId("cmt_reply_1").orElseThrow();
        assertTrue(childComment.getIsReply());
        assertEquals("cmt_parent_1", childComment.getParentId());

        assertEquals(2, predictionRepository.findByThreadsPostId("post_analyze_1").size());
        assertEquals(1, analysisResultRepository.findByThreadsUserIdOrderByCreatedAtDesc("u_anl_003").size());
    }

    @Test
    @DisplayName("IT-ANL-004: Rollback Transaction khi AI Service trả về lỗi 500")
    void shouldRollbackDatabaseWhenAiServiceFails() throws Exception {
        userRepository.save(User.builder()
                .threadsUserId("u_anl_004")
                .username("rollback_user")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        postRepository.save(Post.builder()
                .threadsPostId("post_fail_ai")
                .threadsUserId("u_anl_004")
                .text("Bài test rollback")
                .analyzed(false)
                .totalReplies(0)
                .build());

        wireMockServer.stubFor(WireMock.get(urlPathEqualTo("/v1.0/post_fail_ai/conversation"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "data": [
                                        {"id": "cmt_rb_1", "username": "a", "text": "Bình luận test", "timestamp": "2026-12-11T09:00:00+0000"}
                                    ]
                                }
                                """)));

        wireMockServer.stubFor(WireMock.post(urlEqualTo("/predict/batch"))
                .willReturn(aResponse().withStatus(500).withBody("AI Service Down")));

        MockHttpSession session = createUserSession("u_anl_004", "tok_004");

        assertThrows(Exception.class, () ->
                mockMvc.perform(post("/api/posts/post_fail_ai/analyze").session(session))
        );

        Post postAfter = postRepository.findByThreadsPostId("post_fail_ai").orElseThrow();
        assertFalse(postAfter.getAnalyzed(), "Post không được đánh dấu đã phân tích khi transaction rollback");
        assertTrue(analysisResultRepository.findByThreadsUserIdOrderByCreatedAtDesc("u_anl_004").isEmpty());
        assertTrue(predictionRepository.findByThreadsPostId("post_fail_ai").isEmpty());
    }

    @Test
    @DisplayName("IT-ANL-005: Chặn Non-VIP phân tích khi đã đạt giới hạn 3 lượt/ngày (429 QUOTA_EXCEEDED)")
    void shouldRejectFreeUserExceedingDailyAnalyzeQuota() throws Exception {
        userRepository.save(User.builder()
                .threadsUserId("u_free_limit")
                .username("free_user")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        for (int i = 1; i <= 3; i++) {
            analysisResultRepository.save(AnalysisResult.builder()
                    .threadsPostId("post_old_" + i)
                    .threadsUserId("u_free_limit")
                    .totalComments(1)
                    .nonToxicCount(1)
                    .cleanCount(1)
                    .positiveCount(1)
                    .build());
        }

        MockHttpSession session = createUserSession("u_free_limit", "tok_limit");

        mockMvc.perform(post("/api/posts/post_4th/analyze").session(session))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("QUOTA_EXCEEDED"))
                .andExpect(jsonPath("$.limit").value(3))
                .andExpect(jsonPath("$.remaining").value(0));

        wireMockServer.verify(0, postRequestedFor(urlEqualTo("/predict/batch")));
    }

    @Test
    @DisplayName("IT-ANL-006: VIP đang hoạt động được bỏ qua giới hạn quota 3 lượt/ngày")
    void shouldAllowVipUserToBypassDailyAnalyzeQuota() throws Exception {
        User vipUser = userRepository.save(User.builder()
                .threadsUserId("u_vip_bypass")
                .username("vip_user")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        VipPlan plan = vipPlanRepository.findAll().stream().findFirst().orElseGet(() ->
                vipPlanRepository.save(VipPlan.builder()
                        .planCode("VIP_TEST")
                        .planName("VIP Test")
                        .price(new BigDecimal("99000"))
                        .durationDays(30)
                        .isActive(true)
                        .build())
        );

        userSubscriptionRepository.save(UserSubscription.builder()
                .userId(vipUser.getId())
                .vipPlanId(plan.getId())
                .status("ACTIVE")
                .startAt(OffsetDateTime.now().minusDays(1))
                .endAt(OffsetDateTime.now().plusDays(29))
                .build());

        for (int i = 1; i <= 3; i++) {
            analysisResultRepository.save(AnalysisResult.builder()
                    .threadsPostId("post_vip_old_" + i)
                    .threadsUserId("u_vip_bypass")
                    .totalComments(1)
                    .build());
        }

        MockHttpSession session = createUserSession("u_vip_bypass", "");

        mockMvc.perform(post("/api/posts/post_vip_4th/analyze").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value("post_vip_4th"))
                .andExpect(jsonPath("$.totalComments").value(0));
    }

    @Test
    @DisplayName("IT-ANL-007: GET /api/overview tổng hợp chính xác dữ liệu từ nhiều AnalysisResult trong DB")
    void shouldAggregateOverviewMetricsFromDatabase() throws Exception {
        analysisResultRepository.save(AnalysisResult.builder()
                .threadsPostId("p1")
                .threadsUserId("u_ov_1")
                .totalComments(10)
                .toxicCount(2).nonToxicCount(8)
                .cleanCount(8).offensiveCount(1).hateCount(1)
                .positiveCount(6).neutralCount(2).negativeCount(2)
                .build());

        analysisResultRepository.save(AnalysisResult.builder()
                .threadsPostId("p2")
                .threadsUserId("u_ov_1")
                .totalComments(5)
                .toxicCount(1).nonToxicCount(4)
                .cleanCount(4).offensiveCount(1).hateCount(0)
                .positiveCount(3).neutralCount(1).negativeCount(1)
                .build());

        MockHttpSession session = createUserSession("u_ov_1", "tok");

        mockMvc.perform(get("/api/overview").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalComments").value(15))
                .andExpect(jsonPath("$.totalPostsAnalyzed").value(2))
                .andExpect(jsonPath("$.toxicity.TOXIC").value(3))
                .andExpect(jsonPath("$.toxicity.NON-TOXIC").value(12))
                .andExpect(jsonPath("$.hateSpeech.HATE").value(1))
                .andExpect(jsonPath("$.sentiment.POSITIVE").value(9));
    }

    @Test
    @DisplayName("IT-ANL-008: GET /api/posts/{id}/analysis & /api/analysis/history trả đúng dữ liệu DB và 404 nếu chưa phân tích")
    void shouldReturnPostAnalysisAndHistoryOr404() throws Exception {
        analysisResultRepository.save(AnalysisResult.builder()
                .threadsPostId("p_analyzed")
                .threadsUserId("u_hist_1")
                .totalComments(4)
                .toxicCount(1).nonToxicCount(3)
                .cleanCount(3).offensiveCount(1).hateCount(0)
                .positiveCount(2).neutralCount(1).negativeCount(1)
                .build());

        MockHttpSession session = createUserSession("u_hist_1", "tok");

        mockMvc.perform(get("/api/posts/p_analyzed/analysis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value("p_analyzed"))
                .andExpect(jsonPath("$.totalComments").value(4));

        mockMvc.perform(get("/api/posts/p_not_found/analysis"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/analysis/history").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].threadsPostId").value("p_analyzed"));
    }

    @Test
    @DisplayName("IT-ANL-009: VIP cập nhật và đọc lại ngưỡng AI cá nhân trong bảng native user_settings")
    void shouldPersistUserSettingsForVipUser() throws Exception {
        User vipUser = userRepository.save(User.builder()
                .threadsUserId("u_settings_vip")
                .username("vip_settings")
                .role(User.Role.ADMIN)
                .status(User.UserStatus.ACTIVE)
                .build());

        MockHttpSession session = createUserSession(vipUser.getThreadsUserId(), "tok");

        mockMvc.perform(put("/api/user/settings")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "theme": "light",
                                    "toxicThreshold": 75,
                                    "hateThreshold": 80,
                                    "sentimentThreshold": 65
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.theme").value("light"))
                .andExpect(jsonPath("$.toxicThreshold").value(75))
                .andExpect(jsonPath("$.isVip").value(true));

        mockMvc.perform(get("/api/user/settings").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.theme").value("light"))
                .andExpect(jsonPath("$.toxicThreshold").value(75))
                .andExpect(jsonPath("$.hateThreshold").value(80))
                .andExpect(jsonPath("$.sentimentThreshold").value(65));
    }
}
