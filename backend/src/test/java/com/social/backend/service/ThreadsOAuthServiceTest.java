package com.social.backend.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ThreadsOAuthServiceTest {

    private ThreadsOAuthService threadsOAuthService;

    @BeforeEach
    void setUp() {
        threadsOAuthService = new ThreadsOAuthService();
        ReflectionTestUtils.setField(threadsOAuthService, "threadId", "test_app_12345");
        ReflectionTestUtils.setField(threadsOAuthService, "threadSecret", "test_secret_abc");
        ReflectionTestUtils.setField(threadsOAuthService, "redirectUri", "http://localhost:8080/auth/threads/callback");
    }

    @Test
    @DisplayName("TC-API-011: buildAuthorizationUrl phải tạo đúng định dạng URL OAuth")
    void shouldBuildValidAuthorizationUrl() {
        String url = threadsOAuthService.buildAuthorizationUrl();

        assertNotNull(url, "URL không được null");
        assertTrue(url.startsWith("https://threads.net/oauth/authorize"), "Phải bắt đầu bằng OAuth URL của Threads");
        assertTrue(url.contains("client_id=test_app_12345"), "Phải chứa client_id đã cấu hình");
        assertTrue(url.contains("scope=threads_basic,threads_read_replies,threads_manage_replies&"),
                "Phải chứa các quyền đọc và quản lý bình luận trên Threads");
        assertTrue(url.contains("response_type=code"), "Response type phải là code");
        assertTrue(url.contains("state="), "Phải có tham số state ngẫu nhiên");
        assertTrue(url.contains("redirect_uri="), "Phải chứa redirect_uri");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSendRequestedVisibilityToThreads(boolean hidden) {
        MockRestServiceServer server = MockRestServiceServer.bindTo(
                (RestTemplate) ReflectionTestUtils.getField(threadsOAuthService, "restTemplate")).build();
        var expectedForm = new LinkedMultiValueMap<String, String>();
        expectedForm.add("hide", Boolean.toString(hidden));
        expectedForm.add("access_token", "test_token");

        server.expect(requestTo("https://graph.threads.com/v1.0/123/manage_reply"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().formData(expectedForm))
                .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

        threadsOAuthService.setReplyHidden("123", "test_token", hidden);

        server.verify();
    }

    @Test
    void shouldReportWhenThreadsRequiresModerationPermission() {
        MockRestServiceServer server = MockRestServiceServer.bindTo(
                (RestTemplate) ReflectionTestUtils.getField(threadsOAuthService, "restTemplate")).build();
        server.expect(requestTo("https://graph.threads.com/v1.0/123/manage_reply"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":10}}"));

        var error = assertThrows(ResponseStatusException.class,
                () -> threadsOAuthService.setReplyHidden("123", "test_token", true));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        server.verify();
    }
}

