package com.social.backend.integration;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.social.backend.entity.AdminAuditLog;
import com.social.backend.entity.AnalysisResult;
import com.social.backend.entity.PaymentTransaction;
import com.social.backend.entity.Post;
import com.social.backend.entity.User;
import com.social.backend.entity.UserSubscription;
import com.social.backend.entity.VipPlan;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration Test Luồng F: Cổng quản trị Admin (Auth, Lock/Unlock User + Audit Log, Gói VIP & Thống kê).
 */
@DisplayName("Integration Test - Admin Portal & Audit Logs (Luồng F)")
class AdminIntegrationTest extends BaseIntegrationTest {

    @Test
    @DisplayName("IT-ADM-001: Bảo vệ route Admin khi chưa đăng nhập và đăng nhập thành công qua /api/admin/login")
    void shouldProtectAdminRoutesAndAuthenticateAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized());
        VipPlan plan = vipPlanRepository.findAll().getFirst();
        mockMvc.perform(delete("/api/admin/vip-plans/{id}", plan.getId()))
                .andExpect(status().isUnauthorized());
        assertTrue(vipPlanRepository.existsById(plan.getId()));

        MockHttpSession adminSession = new MockHttpSession();

        mockMvc.perform(post("/api/admin/login")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "username": "admin",
                                    "password": "admin123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.role").value("SUPER_ADMIN"));

        mockMvc.perform(get("/api/admin/users").session(adminSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/vip-plans").session(adminSession))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("IT-ADM-002: Khóa và mở khóa User cập nhật DB và ghi lại AdminAuditLog")
    void shouldLockAndUnlockUserAndWriteAuditLogs() throws Exception {
        User target = userRepository.save(User.builder()
                .threadsUserId("u_target_lock")
                .username("lock_me")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        MockHttpSession adminSession = new MockHttpSession();
        adminSession.setAttribute("admin_logged_in", true);
        adminSession.setAttribute("admin_username", "admin");

        long auditCountBefore = adminAuditLogRepository.count();

        mockMvc.perform(post("/api/admin/users/" + target.getId() + "/lock")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "duration": "7_DAYS",
                                    "reason": "Vi phạm ngôn từ"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        User locked = userRepository.findById(target.getId()).orElseThrow();
        assertEquals(User.UserStatus.BLOCKED, locked.getStatus());
        assertNotNull(locked.getBlockedUntil());

        mockMvc.perform(post("/api/admin/users/" + target.getId() + "/unlock")
                        .session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        List<AdminAuditLog> logs = adminAuditLogRepository.findAll();
        assertEquals(auditCountBefore + 2, logs.size());
        assertTrue(logs.stream().anyMatch(l -> "LOCK_USER".equals(l.getAction()) && "lock_me".equals(l.getTargetId())));
        assertTrue(logs.stream().anyMatch(l -> "UNLOCK_USER".equals(l.getAction()) && "lock_me".equals(l.getTargetId())));
    }

    @Test
    @DisplayName("IT-ADM-003: Tạo VipPlan mới và cấp VIP thủ công cho User")
    void shouldCreateVipPlanAndManualGrantToUser() throws Exception {
        User target = userRepository.save(User.builder()
                .threadsUserId("u_vip_grant")
                .username("lucky_user")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        MockHttpSession adminSession = new MockHttpSession();
        adminSession.setAttribute("admin_logged_in", true);
        adminSession.setAttribute("admin_username", "admin");

        mockMvc.perform(post("/api/admin/vip-plans")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "planCode": "VIP_PROMO_7D",
                                    "planName": "VIP Khuyến Mãi 7 Ngày",
                                    "description": "Gói dùng thử",
                                    "price": 29000,
                                    "durationDays": 7,
                                    "isActive": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planCode").value("VIP_PROMO_7D"));

        VipPlan createdPlan = vipPlanRepository.findByPlanCode("VIP_PROMO_7D").orElseThrow();

        mockMvc.perform(post("/api/admin/subscriptions/manual-grant")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "userId": %d,
                                    "vipPlanId": %d,
                                    "customDurationDays": 14
                                }
                                """.formatted(target.getId(), createdPlan.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertFalse(userSubscriptionRepository.findByUserIdOrderByCreatedAtDesc(target.getId()).isEmpty());
    }

    @Test
    @DisplayName("IT-ADM-004: GET /api/admin/statistics & /toxic-posts-alerts tổng hợp chính xác toàn hệ thống")
    void shouldReturnAdminStatisticsAndToxicAlerts() throws Exception {
        userRepository.save(User.builder()
                .threadsUserId("u_adm_stat")
                .username("user_stat")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        analysisResultRepository.save(AnalysisResult.builder()
                .threadsPostId("hot_toxic_post")
                .threadsUserId("u_adm_stat")
                .totalComments(20)
                .toxicCount(12).nonToxicCount(8)
                .cleanCount(6).offensiveCount(4).hateCount(10)
                .positiveCount(2).neutralCount(4).negativeCount(14)
                .build());

        MockHttpSession adminSession = new MockHttpSession();
        adminSession.setAttribute("admin_logged_in", true);
        adminSession.setAttribute("admin_username", "admin");

        mockMvc.perform(get("/api/admin/statistics").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").value(1))
                .andExpect(jsonPath("$.totalCommentsAnalyzed").value(20))
                .andExpect(jsonPath("$.toxicCount").value(12));

        mockMvc.perform(get("/api/admin/toxic-posts-alerts").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].threadsPostId").value("hot_toxic_post"));
    }

    @Test
    @DisplayName("IT-ADM-005 (BUG-005): PATCH /api/admin/subscriptions/{id}/status với giá trị không hợp lệ trả 400 Bad Request")
    void shouldReturn400WhenUpdatingSubscriptionWithInvalidStatus() throws Exception {
        User target = userRepository.save(User.builder()
                .threadsUserId("u_sub_status")
                .username("sub_user")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        VipPlan plan = vipPlanRepository.findByPlanCode("VIP_30_DAYS")
                .orElseGet(() -> vipPlanRepository.save(VipPlan.builder()
                        .planCode("VIP_30_DAYS")
                        .planName("VIP 30 ngày")
                        .price(new java.math.BigDecimal("99000"))
                        .durationDays(30)
                        .isActive(true)
                        .build()));

        UserSubscription sub = userSubscriptionRepository.save(UserSubscription.builder()
                .userId(target.getId())
                .vipPlanId(plan.getId())
                .status("PENDING")
                .build());

        MockHttpSession adminSession = new MockHttpSession();
        adminSession.setAttribute("admin_logged_in", true);
        adminSession.setAttribute("admin_username", "admin");

        mockMvc.perform(patch("/api/admin/subscriptions/" + sub.getId() + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"ABC\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("chỉ nhận: PENDING, ACTIVE, EXPIRED, CANCELLED, FAILED")));

        mockMvc.perform(patch("/api/admin/subscriptions/" + sub.getId() + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CANCELLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void shouldUpdateDisableAndDeleteAnUnusedVipPlan() throws Exception {
        MockHttpSession admin = createAdminSession();
        VipPlan plan = vipPlanRepository.save(VipPlan.builder()
                .planCode("PLAN_LIFECYCLE").planName("Lifecycle plan")
                .price(BigDecimal.valueOf(25_000)).durationDays(7).isActive(true).build());
        String url = "/api/admin/vip-plans/{id}";

        mockMvc.perform(put(url, plan.getId()).session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"planCode":" plan_lifecycle ","planName":"Updated plan",
                                 "price":30000,"durationDays":14}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("PLAN_LIFECYCLE"))
                .andExpect(jsonPath("$.durationDays").value(14))
                .andExpect(jsonPath("$.isActive").value(true));
        mockMvc.perform(patch(url + "/toggle-active", plan.getId()).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));
        mockMvc.perform(delete(url, plan.getId()).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        assertFalse(vipPlanRepository.existsById(plan.getId()));
    }

    @Test
    void shouldActivateAndReplaceSubscriptionThenRevokeVip() throws Exception {
        MockHttpSession admin = createAdminSession();
        User target = userRepository.save(User.builder()
                .threadsUserId("vip_lifecycle_user").username("vip_lifecycle_user").build());
        VipPlan plan = vipPlanRepository.findAll().getFirst();
        UserSubscription original = userSubscriptionRepository.save(UserSubscription.builder()
                .userId(target.getId()).vipPlanId(plan.getId()).status("PENDING").build());

        mockMvc.perform(patch("/api/admin/subscriptions/{id}/status", original.getId())
                        .session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":" active "}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.startAt").isNotEmpty())
                .andExpect(jsonPath("$.endAt").isNotEmpty());
        mockMvc.perform(delete("/api/admin/vip-plans/{id}", plan.getId()).session(admin))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/admin/subscriptions/manual-grant").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":%d,"vipPlanId":%d}
                                """.formatted(target.getId(), plan.getId())))
                .andExpect(status().isCreated());

        assertEquals("REPLACED", userSubscriptionRepository.findById(original.getId()).orElseThrow().getStatus());
        mockMvc.perform(get("/api/admin/subscriptions").session(admin).param("status", "active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].username").value(target.getUsername()))
                .andExpect(jsonPath("$[0].planCode").value(plan.getPlanCode()))
                .andExpect(jsonPath("$[0].daysRemaining").isNumber());

        mockMvc.perform(post("/api/admin/subscriptions/revoke/{id}", target.getId()).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revokedCount").value(1));
        mockMvc.perform(get("/api/admin/subscriptions").session(admin).param("status", "active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void shouldReportRevenueOverTheSelectedPeriod() throws Exception {
        User target = userRepository.save(User.builder()
                .threadsUserId("revenue_user").username("revenue_user").build());
        seedSuccessfulPayment(target, "revenue_now", 30_000);
        PaymentTransaction previous = seedSuccessfulPayment(target, "revenue_previous", 20_000);
        jdbcTemplate.update("UPDATE payment_transactions SET created_at = ? WHERE id = ?",
                OffsetDateTime.now().minusDays(10), previous.getId());
        MockHttpSession admin = createAdminSession();

        mockMvc.perform(get("/api/admin/subscriptions/stats").session(admin).param("days", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTransactions").value(1))
                .andExpect(jsonPath("$.totalRevenue").value(30_000))
                .andExpect(jsonPath("$.revenueGrowthRate").value(50.0));
        mockMvc.perform(get("/api/admin/subscriptions/stats").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTransactions").value(2))
                .andExpect(jsonPath("$.totalRevenue").value(50_000));
        mockMvc.perform(get("/api/admin/subscriptions/payments").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderCode").value("revenue_now"))
                .andExpect(jsonPath("$[1].orderCode").value("revenue_previous"));
    }

    @Test
    void shouldAggregateUserActivityFromStoredPostsAnalysisAndPayments() throws Exception {
        User target = userRepository.save(User.builder()
                .threadsUserId("activity_user").username("activity_user")
                .status(User.UserStatus.BLOCKED).blockedUntil(LocalDateTime.now().minusDays(1))
                .build());
        postRepository.save(Post.builder().threadsUserId(target.getThreadsUserId())
                .threadsPostId("activity_post").text("Activity fixture").totalReplies(5).build());
        analysisResultRepository.save(AnalysisResult.builder()
                .threadsUserId(target.getThreadsUserId()).threadsPostId("activity_post")
                .totalComments(5).toxicCount(2).hateCount(1).build());
        VipPlan plan = vipPlanRepository.findAll().getFirst();
        userSubscriptionRepository.save(UserSubscription.builder()
                .userId(target.getId()).vipPlanId(plan.getId()).status("EXPIRED").build());
        seedSuccessfulPayment(target, "activity_order", 50_000);
        adminAuditLogRepository.save(AdminAuditLog.builder()
                .adminUsername("admin").action("UNLOCK_USER").targetType("USER")
                .targetId(String.valueOf(target.getId())).description("Activity fixture").build());

        mockMvc.perform(get("/api/admin/users/{id}/activity", target.getId()).session(createAdminSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.status").value("ACTIVE"))
                .andExpect(jsonPath("$.quota.totalCommentsAnalyzed").value(5))
                .andExpect(jsonPath("$.quota.totalSpentVnd").value(50_000.0))
                .andExpect(jsonPath("$.recentPosts[0].toxicPercentage").value(40))
                .andExpect(jsonPath("$.subscriptions[0].planCode").value(plan.getPlanCode()))
                .andExpect(jsonPath("$.payments[0].orderCode").value("activity_order"))
                .andExpect(jsonPath("$.auditLogs[0].action").value("UNLOCK_USER"));
    }

    @Test
    void shouldEstablishAndClearSessionThroughAdminAuthRoutes() throws Exception {
        String login = "/api/admin/auth/login";
        String me = "/api/admin/auth/me";
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(post(login).session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(login).session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"admin","password":"invalid_fixture_password"}
                                """))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(login).session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"admin","password":"admin123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        mockMvc.perform(get(me).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"));
        mockMvc.perform(get("/api/admin/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("SUPER_ADMIN"));
        mockMvc.perform(post("/api/admin/auth/logout").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        mockMvc.perform(get(me).session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRejectInvalidLegacyCredentialsAndInvalidateTheSessionOnLogout() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/api/admin/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/me").session(session)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/login").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"admin","password":"invalid_fixture_password"}
                                """))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/login").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"admin","password":"admin123"}
                                """))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"));
        mockMvc.perform(post("/api/admin/logout").session(session)).andExpect(status().isOk());
        assertTrue(session.isInvalid());
    }

    @Test
    void shouldManageExistingUserAndReportMissingUser() throws Exception {
        MockHttpSession admin = createAdminSession();
        User target = userRepository.save(User.builder()
                .threadsUserId("managed_user").username("managed_user").build());
        String userUrl = "/api/admin/users/{id}";

        mockMvc.perform(get(userUrl, target.getId()).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("managed_user"));
        mockMvc.perform(get(userUrl, Long.MAX_VALUE).session(admin)).andExpect(status().isNotFound());
        mockMvc.perform(get(userUrl + "/activity", Long.MAX_VALUE).session(admin))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch(userUrl + "/status", target.getId()).session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch(userUrl + "/status", target.getId()).session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"UNKNOWN\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch(userUrl + "/status", target.getId()).session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
        mockMvc.perform(post(userUrl + "/lock", target.getId()).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blockedUntil").isNotEmpty());
        mockMvc.perform(post(userUrl + "/unlock", Long.MAX_VALUE).session(admin))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(userUrl + "/lock", Long.MAX_VALUE).session(admin))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/audit-logs").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].action", hasItem("LOCK_USER")));
    }

    @Test
    void shouldRejectSubscriptionChangesWithMissingDependencies() throws Exception {
        MockHttpSession admin = createAdminSession();
        VipPlan plan = vipPlanRepository.findAll().getFirst();
        String planJson = """
                {"planCode":"%s","planName":"Existing plan","price":30000,"durationDays":14}
                """.formatted(plan.getPlanCode());

        mockMvc.perform(post("/api/admin/vip-plans").session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content(planJson))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/vip-plans/{id}", Long.MAX_VALUE).session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content(planJson))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/admin/vip-plans/{id}/toggle-active", Long.MAX_VALUE).session(admin))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/admin/subscriptions/manual-grant").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":" + Long.MAX_VALUE + ",\"vipPlanId\":" + plan.getId() + "}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/admin/subscriptions/revoke/{id}", Long.MAX_VALUE).session(admin))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldReportAiAsOfflineWhenTheHealthCallFails() throws Exception {
        wireMockServer.stubFor(WireMock.get(WireMock.urlEqualTo("/health"))
                .willReturn(WireMock.aResponse().withStatus(503)));

        mockMvc.perform(get("/api/admin/ai-health").session(createAdminSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OFFLINE"));
    }

    @Test
    void shouldReportAiModelAvailabilityAndSampleInferenceLatency() throws Exception {
        wireMockServer.stubFor(WireMock.get(WireMock.urlEqualTo("/health"))
                .willReturn(WireMock.aResponse().withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"device":"cpu","models":{"toxicity":true},"teencode":{"status":"ready"}}
                                """)));
        wireMockServer.stubFor(WireMock.post(WireMock.urlEqualTo("/predict"))
                .willReturn(WireMock.aResponse().withHeader("Content-Type", "application/json")
                        .withBody("{\"text\":\"test prediction\"}")));

        mockMvc.perform(get("/api/admin/ai-health").session(createAdminSession()).param("testInfer", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.device").value("cpu"))
                .andExpect(jsonPath("$.models.toxicity").value(true))
                .andExpect(jsonPath("$.teencode.status").value("ready"))
                .andExpect(jsonPath("$.inferenceLatencyMs").isNumber());
        wireMockServer.verify(1, WireMock.postRequestedFor(WireMock.urlEqualTo("/predict")));
    }

    @Test
    void shouldCalculateGrowthFromComparablePeriodsAndRankToxicPosts() throws Exception {
        User currentUser = userRepository.save(User.builder().threadsUserId("current_admin_stats")
                .username("current_admin_stats").build());
        User previousUser = userRepository.save(User.builder().threadsUserId("previous_admin_stats")
                .username("previous_admin_stats").build());
        AnalysisResult previous = analysisResultRepository.save(AnalysisResult.builder()
                .threadsUserId(previousUser.getThreadsUserId()).threadsPostId("previous_stats_post")
                .totalComments(5).toxicCount(1).build());
        analysisResultRepository.save(AnalysisResult.builder()
                .threadsUserId(currentUser.getThreadsUserId()).threadsPostId("current_stats_post")
                .totalComments(10).toxicCount(4).build());
        postRepository.save(Post.builder().threadsUserId(currentUser.getThreadsUserId())
                .threadsPostId("current_stats_post").text("Ranked fixture").build());
        LocalDateTime previousPeriod = LocalDateTime.now().minusDays(10);
        jdbcTemplate.update("UPDATE analysis_results SET created_at = ? WHERE id = ?",
                previousPeriod, previous.getId());
        jdbcTemplate.update("UPDATE users SET created_at = ? WHERE id = ?", previousPeriod, previousUser.getId());

        MockHttpSession admin = createAdminSession();
        mockMvc.perform(get("/api/admin/statistics").session(admin).param("days", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").value(2))
                .andExpect(jsonPath("$.newUsersCount").value(1))
                .andExpect(jsonPath("$.usersGrowthRate").value(0.0))
                .andExpect(jsonPath("$.totalCommentsAnalyzed").value(10))
                .andExpect(jsonPath("$.commentsGrowthRate").value(100.0));
        mockMvc.perform(get("/api/admin/toxic-posts-alerts").session(admin).param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].threadsPostId").value("current_stats_post"))
                .andExpect(jsonPath("$[0].postText").value("Ranked fixture"));
    }

    private MockHttpSession createAdminSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("admin_logged_in", true);
        session.setAttribute("admin_username", "admin");
        return session;
    }

    private PaymentTransaction seedSuccessfulPayment(User target, String orderCode, int amount) {
        return paymentTransactionRepository.save(PaymentTransaction.builder()
                .userId(target.getId()).orderCode(orderCode).paymentProvider("PAYOS")
                .amount(BigDecimal.valueOf(amount)).status("SUCCESS").build());
    }
}
