package com.social.backend.integration;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PreCheckIntegrationTest extends BaseIntegrationTest {

    private static final String PRE_CHECK = "/api/analysis/pre-check";
    private static final String EXPLAIN = "/explain";

    @Test
    void shouldReportRiskWithUserThresholdsAndMergeTokenScores() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO user_settings (threads_user_id, toxic_threshold, hate_threshold, sentiment_threshold)
                VALUES (?, 95, 60, 60)
                """, "precheck_user");
        stubExplanation("Risky fixture", """
                {
                  "text": "Risky fixture",
                  "processed_text": "risky fixture",
                  "toxicity": {
                    "label_id": 1, "label": "TOXIC", "confidence": 0.9,
                    "probabilities": {"TOXIC": 0.9},
                    "top_tokens": [{"token":"Risky","start":0,"end":5,"score":0.2,"impact_percent":12}]
                  },
                  "hate_speech": {
                    "label_id": 1, "label": "OFFENSIVE", "confidence": 0.8,
                    "probabilities": {"OFFENSIVE": 0.8},
                    "top_tokens": [{"token":"risky","start":0,"end":5,"score":0.5,"impact_percent":20}]
                  },
                  "sentiment": {
                    "label_id": 0, "label": "NEGATIVE", "confidence": 0.7,
                    "probabilities": {"NEGATIVE": 0.7},
                    "top_tokens": [{"token":"fixture","start":6,"end":13,"score":0.005,"impact_percent":0.5}]
                  }
                }
                """);

        mockMvc.perform(post(PRE_CHECK).session(createUserSession("precheck_user", ""))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"Risky fixture","targetType":"REPLY"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processedText").value("risky fixture"))
                .andExpect(jsonPath("$.safetyScore").value(29))
                .andExpect(jsonPath("$.riskLevel").value("HIGH_RISK"))
                .andExpect(jsonPath("$.exceededUserThreshold").value(true))
                .andExpect(jsonPath("$.thresholdWarnings", hasSize(2)))
                .andExpect(jsonPath("$.thresholdWarnings[0]", containsString("80%")))
                .andExpect(jsonPath("$.riskyTokens", hasSize(1)))
                .andExpect(jsonPath("$.riskyTokens[0].score").value(0.5))
                .andExpect(jsonPath("$.suggestions[0].flaggedPhrase").value("risky"));
    }

    @Test
    void shouldUseDefaultThresholdsForSafeDraft() throws Exception {
        stubExplanation("Helpful fixture", """
                {
                  "text": "Helpful fixture",
                  "processed_text": "helpful fixture",
                  "toxicity": {"label_id":0,"label":"NON-TOXIC","confidence":0.98,"probabilities":{"TOXIC":0.02}},
                  "hate_speech": {"label_id":0,"label":"CLEAN","confidence":0.98,"probabilities":{"HATE":0.01,"OFFENSIVE":0.01}},
                  "sentiment": {"label_id":2,"label":"POSITIVE","confidence":0.98,"probabilities":{"NEGATIVE":0.01}}
                }
                """);

        mockMvc.perform(post(PRE_CHECK).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"Helpful fixture","targetType":"POST"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.riskLevel").value("SAFE"))
                .andExpect(jsonPath("$.safetyScore").value(98))
                .andExpect(jsonPath("$.exceededUserThreshold").value(false))
                .andExpect(jsonPath("$.suggestions").isEmpty());
    }

    @Test
    void shouldRejectBlankDraftWithoutCallingAiService() throws Exception {
        mockMvc.perform(post(PRE_CHECK).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"   ","targetType":"POST"}
                                """))
                .andExpect(status().isBadRequest());

        wireMockServer.verify(0, postRequestedFor(urlEqualTo(EXPLAIN)));
    }

    private void stubExplanation(String draft, String response) {
        wireMockServer.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo(EXPLAIN))
                .withRequestBody(matchingJsonPath("$.text", equalTo(draft)))
                .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(response)));
    }
}
