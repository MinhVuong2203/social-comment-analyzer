package com.social.backend.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration Test Luồng A: Kiểm tra trạng thái Backend, Database và AI Service.
 */
@DisplayName("Integration Test - System Health (Luồng A)")
class SystemHealthIntegrationTest extends BaseIntegrationTest {

    @Test
    @DisplayName("IT-SYS-001: GET /api/health xác nhận kết nối Spring Boot & Database thật thành công")
    void shouldReturnUpAndConnectedDatabase() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("Spring Boot Backend"))
                .andExpect(jsonPath("$.database").value("CONNECTED"));
    }

    @Test
    @DisplayName("IT-SYS-002: GET /api/health/ai trả về UP khi AI Service phản hồi healthy")
    void shouldReturnAiUpWhenAiServiceHealthy() throws Exception {
        wireMockServer.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/health"))
                .withHeader("X-API-Key", equalTo("test_ai_api_key"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "status": "healthy",
                                    "device": "cpu",
                                    "models": {
                                        "toxicity": true,
                                        "hate_speech": true,
                                        "sentiment": true
                                    }
                                }
                                """)));

        mockMvc.perform(get("/api/health/ai"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.aiService.status").value("healthy"))
                .andExpect(jsonPath("$.aiService.models.toxicity").value(true))
                .andExpect(jsonPath("$.aiService.models.hate_speech").value(true))
                .andExpect(jsonPath("$.aiService.models.sentiment").value(true));
    }

    @Test
    @DisplayName("IT-SYS-003: GET /api/health/ai trả về 503 DOWN khi AI Service lỗi")
    void shouldReturn503WhenAiServiceDown() throws Exception {
        wireMockServer.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/health"))
                .willReturn(aResponse()
                        .withStatus(503)
                        .withBody("Service Unavailable")));

        mockMvc.perform(get("/api/health/ai"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.error").exists());
    }
}
