package com.social.backend.integration;

import com.social.backend.entity.AdminAuditLog;
import com.social.backend.entity.AnalysisResult;
import com.social.backend.entity.User;
import com.social.backend.entity.UserSubscription;
import com.social.backend.entity.VipPlan;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
}
