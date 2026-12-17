package com.social.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.social.backend.dto.AiDto;
import com.social.backend.service.PreCheckService;
import com.social.backend.util.ExcelReportExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith({MockitoExtension.class, ExcelReportExtension.class})
class PreCheckControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private PreCheckService preCheckService;

    @BeforeEach
    void setUp() {
        PreCheckController controller = new PreCheckController(preCheckService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("TC-PRECHECK-API-001: Kiểm tra nháp hợp lệ -> 200 OK kèm điểm an toàn")
    void shouldReturn200ForValidPreCheckDraft() throws Exception {
        AiDto.PreCheckRequest req = new AiDto.PreCheckRequest("Bài viết rất hay", "POST");
        AiDto.ExplainResponse explain = new AiDto.ExplainResponse(
                "Bài viết rất hay", "bài viết rất hay", "phobert_occlusion", List.of(),
                new AiDto.TaskExplanationDto(0, "NON-TOXIC", 0.96, Map.of("NON-TOXIC", 0.96, "TOXIC", 0.04), "OK", List.of(), List.of()),
                new AiDto.TaskExplanationDto(0, "CLEAN", 0.97, Map.of("CLEAN", 0.97, "OFFENSIVE", 0.02, "HATE", 0.01), "OK", List.of(), List.of()),
                new AiDto.TaskExplanationDto(2, "POSITIVE", 0.95, Map.of("NEGATIVE", 0.02, "NEUTRAL", 0.03, "POSITIVE", 0.95), "OK", List.of(), List.of())
        );
        AiDto.PreCheckResponse mockResp = new AiDto.PreCheckResponse(
                "Bài viết rất hay", "bài viết rất hay", 97, "SAFE",
                "Nội dung an toàn.", false, List.of(), List.of(), List.of(), explain
        );

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("threads_user_id", "user_pre_1");
        when(preCheckService.checkDraft("Bài viết rất hay", "POST", "user_pre_1")).thenReturn(mockResp);

        mockMvc.perform(post("/api/analysis/pre-check")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.safetyScore").value(97))
                .andExpect(jsonPath("$.riskLevel").value("SAFE"));
    }

    @Test
    @DisplayName("TC-PRECHECK-API-002: Nội dung nháp rỗng -> 400 Bad Request")
    void shouldReturn400ForBlankDraft() throws Exception {
        AiDto.PreCheckRequest req = new AiDto.PreCheckRequest("   ", "POST");

        mockMvc.perform(post("/api/analysis/pre-check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }
}
