package com.social.backend.integration;

import com.social.backend.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

import java.time.LocalDateTime;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration Test Luồng B: Đăng nhập Threads OAuth, đồng bộ User DB và quản lý HttpSession.
 */
@DisplayName("Integration Test - Threads OAuth & Session (Luồng B)")
class ThreadsOAuthIntegrationTest extends BaseIntegrationTest {

    @Test
    void shouldRedirectToThreadsAndHandleDeniedOrMissingAuthorization() throws Exception {
        mockMvc.perform(get("/auth/threads"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("https://threads.net/oauth/authorize?")))
                .andExpect(header().string("Location", containsString("response_type=code")));
        mockMvc.perform(get("/auth/threads/callback").param("error", "access_denied"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("error=access_denied")));
        mockMvc.perform(get("/auth/threads/callback"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("error=no_code")));
        wireMockServer.verify(0, postRequestedFor(urlEqualTo("/oauth/access_token")));
    }

    @Test
    void shouldRedirectToLoginWhenThreadsCannotExchangeTheCode() throws Exception {
        wireMockServer.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/oauth/access_token"))
                .willReturn(aResponse().withStatus(503)));
        mockMvc.perform(get("/auth/threads/callback").param("code", "fixture_code"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("error=oauth_failed")));
        assertEquals(0, userRepository.count());
    }

    @Test
    void shouldInvalidateActiveSessionWhenAccountIsBlocked() throws Exception {
        userRepository.save(User.builder().threadsUserId("blocked_session").username("blocked_session")
                .status(User.UserStatus.BLOCKED).blockedUntil(LocalDateTime.now().plusDays(1))
                .blockReason("Fixture moderation").build());
        MockHttpSession session = createUserSession("blocked_session", "");

        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.authenticated").value(false))
                .andExpect(jsonPath("$.blockedUntil").isNotEmpty())
                .andExpect(jsonPath("$.blockReason").value("Fixture moderation"));
        assertTrue(session.isInvalid());
    }

    @Test
    void shouldUnlockAccountWhenBlockHasExpired() throws Exception {
        User user = userRepository.save(User.builder().threadsUserId("expired_block").username("expired_block")
                .status(User.UserStatus.BLOCKED).blockedUntil(LocalDateTime.now().minusDays(1)).build());
        mockMvc.perform(get("/api/auth/me").session(createUserSession("expired_block", "")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        assertEquals(User.UserStatus.ACTIVE, userRepository.findById(user.getId()).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("IT-AUTH-001: Đăng nhập lần đầu tạo mới User vào DB và thiết lập Session")
    void shouldCreateNewUserAndEstablishSessionOnFirstLogin() throws Exception {
        wireMockServer.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/oauth/access_token"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "access_token": "threads_token_new_user",
                                    "user_id": "th_user_001"
                                }
                                """)));

        wireMockServer.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlPathEqualTo("/me"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "id": "th_user_001",
                                    "username": "minh_threads",
                                    "name": "Hoang Minh",
                                    "threads_profile_picture_url": "https://cdn.threads.net/avatar1.jpg"
                                }
                                """)));

        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(get("/auth/threads/callback")
                        .param("code", "auth_code_123")
                        .session(session))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "http://localhost:5173/"));

        User saved = userRepository.findByThreadsUserId("th_user_001").orElse(null);
        assertNotNull(saved, "User mới phải được lưu vào DB");
        assertEquals("minh_threads", saved.getUsername());
        assertEquals(User.Role.USER, saved.getRole());
        assertEquals(User.UserStatus.ACTIVE, saved.getStatus());

        assertEquals("th_user_001", session.getAttribute("threads_user_id"));
        assertEquals("threads_token_new_user", session.getAttribute("threads_access_token"));
    }

    @Test
    @DisplayName("IT-AUTH-002: Đăng nhập lại cập nhật thông tin User cũ mà không tạo trùng")
    void shouldUpdateExistingUserOnReLogin() throws Exception {
        userRepository.save(User.builder()
                .threadsUserId("th_user_002")
                .username("old_name")
                .name("Old Display Name")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        wireMockServer.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/oauth/access_token"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "access_token": "threads_token_refreshed",
                                    "user_id": "th_user_002"
                                }
                                """)));

        wireMockServer.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlPathEqualTo("/me"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "id": "th_user_002",
                                    "username": "new_name",
                                    "name": "New Display Name",
                                    "threads_profile_picture_url": "https://cdn.threads.net/new.jpg"
                                }
                                """)));

        mockMvc.perform(get("/auth/threads/callback")
                        .param("code", "auth_code_456"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "http://localhost:5173/"));

        assertEquals(1, userRepository.count());
        User updated = userRepository.findByThreadsUserId("th_user_002").orElseThrow();
        assertEquals("new_name", updated.getUsername());
        assertEquals("New Display Name", updated.getName());
    }

    @Test
    @DisplayName("IT-AUTH-003: Chặn đăng nhập và không tạo Session khi User bị Admin khóa (BLOCKED)")
    void shouldRejectBlockedUserOnOAuthCallback() throws Exception {
        userRepository.save(User.builder()
                .threadsUserId("th_blocked_003")
                .username("blocked_user")
                .role(User.Role.USER)
                .status(User.UserStatus.BLOCKED)
                .blockReason("Spam binh luan")
                .build());

        wireMockServer.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/oauth/access_token"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "access_token": "blocked_token",
                                    "user_id": "th_blocked_003"
                                }
                                """)));

        wireMockServer.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlPathEqualTo("/me"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "id": "th_blocked_003",
                                    "username": "blocked_user",
                                    "name": "Blocked"
                                }
                                """)));

        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(get("/auth/threads/callback")
                        .param("code", "auth_code_blocked")
                        .session(session))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("error=account_blocked")));

        assertNull(session.getAttribute("threads_user_id"), "User bị khóa không được phép có session");
    }

    @Test
    @DisplayName("IT-AUTH-004: Kiểm tra vòng đời /api/auth/me và /api/auth/logout")
    void shouldGetCurrentUserAndInvalidateSessionOnLogout() throws Exception {
        userRepository.save(User.builder()
                .threadsUserId("th_user_004")
                .username("active_user")
                .name("Active User")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        MockHttpSession session = createUserSession("th_user_004", "valid_token");
        session.setAttribute("threads_username", "active_user");

        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.id").value("th_user_004"))
                .andExpect(jsonPath("$.username").value("active_user"));

        mockMvc.perform(post("/api/auth/logout").session(session))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.authenticated").value(false));
    }
}
