package com.social.backend.service;

import com.social.backend.dto.AiDto;
import com.social.backend.util.ExcelReportExtension;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, ExcelReportExtension.class})
class PreCheckServiceTest {

    @Mock
    private AiServiceClient aiServiceClient;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @InjectMocks
    private PreCheckService preCheckService;

    private AiDto.ExplainResponse buildExplain(
            String text,
            String toxLabel, double toxProb,
            String hateLabel, double hateProb, double offProb,
            String sentLabel, double negProb,
            List<AiDto.TokenHighlightDto> topTokens
    ) {
        return new AiDto.ExplainResponse(
                text,
                text.toLowerCase(),
                "phobert_occlusion",
                List.of(),
                new AiDto.TaskExplanationDto(
                        "TOXIC".equals(toxLabel) ? 1 : 0,
                        toxLabel,
                        "TOXIC".equals(toxLabel) ? toxProb : 1.0 - toxProb,
                        Map.of("NON-TOXIC", 1.0 - toxProb, "TOXIC", toxProb),
                        "Tox summary",
                        topTokens,
                        topTokens
                ),
                new AiDto.TaskExplanationDto(
                        "HATE".equals(hateLabel) ? 2 : "OFFENSIVE".equals(hateLabel) ? 1 : 0,
                        hateLabel,
                        0.85,
                        Map.of("CLEAN", Math.max(0.0, 1.0 - hateProb - offProb), "OFFENSIVE", offProb, "HATE", hateProb),
                        "Hate summary",
                        topTokens,
                        topTokens
                ),
                new AiDto.TaskExplanationDto(
                        "NEGATIVE".equals(sentLabel) ? 0 : 2,
                        sentLabel,
                        0.88,
                        Map.of("NEGATIVE", negProb, "NEUTRAL", 0.1, "POSITIVE", Math.max(0.0, 0.9 - negProb)),
                        "Sent summary",
                        List.of(),
                        List.of()
                )
        );
    }

    @Test
    @DisplayName("TC-PRECHECK-001: Nháp chứa từ công kích nặng -> HIGH_RISK, gợi ý viết lại và cảnh báo vượt ngưỡng")
    void checkDraftHighRiskReturnsSuggestionsAndThresholdWarnings() {
        String text = "Nói thật quá ngu và vô dụng";
        List<AiDto.TokenHighlightDto> tokens = List.of(
                new AiDto.TokenHighlightDto("ngu", 13, 16, 0.45, 45.0, "supports")
        );
        AiDto.ExplainResponse explain = buildExplain(
                text, "TOXIC", 0.92, "HATE", 0.78, 0.12, "NEGATIVE", 0.85, tokens
        );

        when(aiServiceClient.explain(text)).thenReturn(explain);
        when(jdbcTemplate.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(Map.of(
                        "toxic_threshold", 40,
                        "hate_threshold", 50,
                        "sentiment_threshold", 60
                )));

        AiDto.PreCheckResponse res = preCheckService.checkDraft(text, "POST", "user_1");

        assertEquals("HIGH_RISK", res.riskLevel());
        assertTrue(res.safetyScore() < 55);
        assertTrue(res.exceededUserThreshold());
        assertFalse(res.thresholdWarnings().isEmpty());
        assertTrue(res.suggestions().stream().anyMatch(s -> "ngu".equalsIgnoreCase(s.flaggedPhrase())));
        assertFalse(res.riskyTokens().isEmpty());
    }

    @Test
    @DisplayName("TC-PRECHECK-002: Nháp bình luận OFFENSIVE nhưng không quá cực đoan -> CAUTION")
    void checkDraftOffensiveReturnsCaution() {
        String text = "Nghe cũng hơi tệ hại đấy";
        List<AiDto.TokenHighlightDto> tokens = List.of(
                new AiDto.TokenHighlightDto("tệ", 13, 15, 0.25, 25.0, "supports")
        );
        AiDto.ExplainResponse explain = buildExplain(
                text, "NON-TOXIC", 0.30, "OFFENSIVE", 0.05, 0.65, "NEGATIVE", 0.62, tokens
        );

        when(aiServiceClient.explain(text)).thenReturn(explain);
        when(jdbcTemplate.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        AiDto.PreCheckResponse res = preCheckService.checkDraft(text, "REPLY", "user_2");

        assertEquals("CAUTION", res.riskLevel());
        assertTrue(res.safetyScore() >= 55 && res.safetyScore() < 80);
        assertTrue(res.suggestions().stream().anyMatch(s -> "tệ hại".equalsIgnoreCase(s.flaggedPhrase())));
    }

    @Test
    @DisplayName("TC-PRECHECK-003: Nháp tích cực, lành mạnh -> SAFE với Safety Score cao")
    void checkDraftCleanReturnsSafe() {
        String text = "Bài chia sẻ hôm nay rất hay và truyền cảm hứng!";
        AiDto.ExplainResponse explain = buildExplain(
                text, "NON-TOXIC", 0.04, "CLEAN", 0.01, 0.02, "POSITIVE", 0.05, List.of()
        );

        when(aiServiceClient.explain(text)).thenReturn(explain);

        AiDto.PreCheckResponse res = preCheckService.checkDraft(text, "POST", null);

        assertEquals("SAFE", res.riskLevel());
        assertTrue(res.safetyScore() >= 90);
        assertFalse(res.exceededUserThreshold());
        assertTrue(res.thresholdWarnings().isEmpty());
        assertTrue(res.suggestions().isEmpty());
    }
}
