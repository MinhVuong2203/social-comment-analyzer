package com.social.backend.integration;

import com.social.backend.entity.Comment;
import com.social.backend.entity.Post;
import com.social.backend.entity.Prediction;
import com.social.backend.entity.User;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration Test Luồng D: Thống kê chi tiết bài viết, xuất báo cáo XLSX/CSV/JSON và kiểm soát quota export.
 */
@DisplayName("Integration Test - Statistics & Export (Luồng D)")
class StatisticsIntegrationTest extends BaseIntegrationTest {

    private void seedAnalyzedPost(String userId, String postId) {
        userRepository.save(User.builder()
                .threadsUserId(userId)
                .username("stat_user")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());

        postRepository.save(Post.builder()
                .threadsPostId(postId)
                .threadsUserId(userId)
                .text("Bài viết thống kê chi tiết")
                .analyzed(true)
                .totalReplies(2)
                .build());

        commentRepository.save(Comment.builder()
                .threadsCommentId("sc_1")
                .threadsPostId(postId)
                .username("alice")
                .text("Bài viết rất hay và bổ ích")
                .threadsTimestamp("2026-12-11T08:00:00+0000")
                .build());

        commentRepository.save(Comment.builder()
                .threadsCommentId("sc_2")
                .threadsPostId(postId)
                .username("bob")
                .text("Nội dung tệ quá")
                .threadsTimestamp("2026-12-11T09:00:00+0000")
                .build());

        predictionRepository.save(Prediction.builder()
                .threadsCommentId("sc_1")
                .threadsPostId(postId)
                .toxicityLabel("NON-TOXIC").toxicityConfidence(0.98)
                .hateSpeechLabel("CLEAN").hateSpeechConfidence(0.97)
                .sentimentLabel("POSITIVE").sentimentConfidence(0.99)
                .build());

        predictionRepository.save(Prediction.builder()
                .threadsCommentId("sc_2")
                .threadsPostId(postId)
                .toxicityLabel("TOXIC").toxicityConfidence(0.92)
                .hateSpeechLabel("OFFENSIVE").hateSpeechConfidence(0.88)
                .sentimentLabel("NEGATIVE").sentimentConfidence(0.95)
                .build());
    }

    @Test
    @DisplayName("IT-STAT-001: GET /api/statistics/posts/{postId} tổng hợp số liệu từ DB chính xác")
    void shouldReturnPostStatisticsFromDatabase() throws Exception {
        seedAnalyzedPost("u_stat_1", "post_stat_1");
        MockHttpSession session = createUserSession("u_stat_1", "");

        mockMvc.perform(get("/api/statistics/posts/post_stat_1").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value("post_stat_1"))
                .andExpect(jsonPath("$.totalReplies").value(2))
                .andExpect(jsonPath("$.analyzedReplies").value(2))
                .andExpect(jsonPath("$.positive.count").value(1))
                .andExpect(jsonPath("$.negative.count").value(1))
                .andExpect(jsonPath("$.toxic.count").value(1));
    }

    @Test
    @DisplayName("IT-STAT-002: Xuất file Excel (.xlsx) hợp lệ qua Apache POI và ghi log vào export_logs")
    void shouldExportValidXlsxAndRecordExportLog() throws Exception {
        seedAnalyzedPost("u_stat_2", "post_stat_2");
        MockHttpSession session = createUserSession("u_stat_2", "");

        MvcResult result = mockMvc.perform(get("/api/statistics/posts/post_stat_2/export")
                        .param("format", "xlsx")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andReturn();

        byte[] content = result.getResponse().getContentAsByteArray();
        assertTrue(content.length > 0);

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(content))) {
            assertTrue(wb.getNumberOfSheets() >= 1);
            assertEquals("comment_id", wb.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
            assertEquals(3, wb.getSheetAt(0).getPhysicalNumberOfRows(), "1 header + 2 comments");
        }

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM export_logs WHERE threads_user_id = ?",
                Integer.class,
                "u_stat_2"
        );
        assertEquals(1, count);
    }

    @Test
    @DisplayName("IT-STAT-003: Chặn Non-VIP xuất báo cáo khi vượt quota 3 lượt/ngày (429 QUOTA_EXCEEDED)")
    void shouldRejectExportWhenFreeQuotaExceeded() throws Exception {
        seedAnalyzedPost("u_stat_limit", "post_stat_limit");
        MockHttpSession session = createUserSession("u_stat_limit", "");

        for (int i = 0; i < 3; i++) {
            jdbcTemplate.update(
                    "INSERT INTO export_logs (threads_user_id, post_id, format, created_at) VALUES (?, ?, 'csv', NOW())",
                    "u_stat_limit", "post_stat_limit"
            );
        }

        mockMvc.perform(get("/api/statistics/posts/post_stat_limit/export")
                        .param("format", "csv")
                        .session(session))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("QUOTA_EXCEEDED"))
                .andExpect(jsonPath("$.limit").value(3));
    }

    @Test
    void shouldConvertHeatmapToRequestedTimezoneAndSummarizeToxicComments() throws Exception {
        seedAnalyzedPost("heatmap_user", "heatmap_post");
        jdbcTemplate.update("UPDATE comments SET threads_timestamp = ? WHERE threads_comment_id = ?",
                "2026-12-11T18:00:00Z", "sc_2");
        jdbcTemplate.update("UPDATE predictions SET hate_speech_label = ? WHERE threads_comment_id = ?",
                "HATE", "sc_2");

        mockMvc.perform(get("/api/statistics/heatmap")
                        .session(createUserSession("heatmap_user", ""))
                        .param("postId", "heatmap_post")
                        .param("tz", "Asia/Ho_Chi_Minh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAnalyzed").value(2))
                .andExpect(jsonPath("$.totalToxic").value(1))
                .andExpect(jsonPath("$.totalHate").value(1))
                .andExpect(jsonPath("$.overallToxicPercent").value(50.0))
                .andExpect(jsonPath("$.insights.peakSlot.dayOfWeek").value(5))
                .andExpect(jsonPath("$.insights.peakSlot.hour").value(1))
                .andExpect(jsonPath("$.cells[1].sampleToxicComments[0].commentId").value("sc_2"));
    }

    @Test
    void shouldFilterHeatmapByDateAndCountInvalidTimestamps() throws Exception {
        seedAnalyzedPost("heatmap_user", "heatmap_post");
        jdbcTemplate.update("UPDATE comments SET threads_timestamp = ? WHERE threads_comment_id = ?",
                Instant.now().minus(3, ChronoUnit.DAYS).toString(), "sc_1");
        jdbcTemplate.update("UPDATE comments SET threads_timestamp = ? WHERE threads_comment_id = ?",
                "invalid-timestamp", "sc_2");

        mockMvc.perform(get("/api/statistics/heatmap")
                        .session(createUserSession("heatmap_user", ""))
                        .param("days", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.daysApplied").value(1))
                .andExpect(jsonPath("$.totalAnalyzed").value(0))
                .andExpect(jsonPath("$.skippedInvalidTimestamp").value(1))
                .andExpect(jsonPath("$.dailyTotals", hasSize(7)))
                .andExpect(jsonPath("$.hourlyTotals", hasSize(24)))
                .andExpect(jsonPath("$.cells").isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
            "controversy, desc, comparison_a",
            "sentiment, desc, comparison_b",
            "sentiment, asc, comparison_a",
            "toxic, desc, comparison_a",
            "toxic, asc, comparison_b",
            "newest, desc, comparison_b",
            "newest, asc, comparison_a",
            "replies, desc, comparison_a",
            "replies, asc, comparison_b",
            "controversy, asc, comparison_b"
    })
    void shouldRankOnlyAnalyzedPostsUsingRequestedSort(String sortBy, String order, String firstPost)
            throws Exception {
        seedAnalyzedPost("comparison_user", "comparison_a");
        jdbcTemplate.update("UPDATE posts SET threads_timestamp = ? WHERE threads_post_id = ?",
                "2026-12-10T08:00:00Z", "comparison_a");
        postRepository.save(Post.builder()
                .threadsPostId("comparison_b")
                .threadsUserId("comparison_user")
                .threadsTimestamp("2026-12-11T08:00:00Z")
                .analyzed(true)
                .build());
        postRepository.save(Post.builder()
                .threadsPostId("comparison_unanalyzed")
                .threadsUserId("comparison_user")
                .analyzed(false)
                .build());
        commentRepository.save(Comment.builder()
                .threadsCommentId("comparison_b_comment")
                .threadsPostId("comparison_b")
                .text("A positive reply")
                .build());
        predictionRepository.save(Prediction.builder()
                .threadsCommentId("comparison_b_comment").threadsPostId("comparison_b")
                .toxicityLabel("NON-TOXIC").hateSpeechLabel("CLEAN").sentimentLabel("POSITIVE")
                .build());

        mockMvc.perform(get("/api/statistics/compare")
                        .session(createUserSession("comparison_user", ""))
                        .param("sortBy", sortBy)
                        .param("order", order))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPosts").value(3))
                .andExpect(jsonPath("$.analyzedPosts").value(2))
                .andExpect(jsonPath("$.unanalyzedPosts").value(1))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].postId").value(firstPost))
                .andExpect(jsonPath("$.highlights.mostToxic.postId").value("comparison_a"))
                .andExpect(jsonPath("$.highlights.mostPositive.netSentiment").value(100.0));
    }

    @Test
    void shouldFilterComparisonByMinimumCommentCount() throws Exception {
        seedAnalyzedPost("comparison_user", "comparison_a");

        mockMvc.perform(get("/api/statistics/compare")
                        .session(createUserSession("comparison_user", ""))
                        .param("minComments", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analyzedPosts").value(1))
                .andExpect(jsonPath("$.minCommentsApplied").value(3))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"heatmap, tz, Invalid/Zone", "heatmap, days, 0", "compare, sortBy, invalid",
            "compare, order, invalid", "compare, minComments, -1"})
    void shouldRejectInvalidStatisticsFilters(String endpoint, String parameter, String value)
            throws Exception {
        mockMvc.perform(get("/api/statistics/{endpoint}", endpoint)
                        .session(createUserSession("statistics_user", ""))
                        .param(parameter, value))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldExportCsvAndRejectUnsupportedFormatWithoutUsingQuota() throws Exception {
        seedAnalyzedPost("export_user", "export_post");
        MockHttpSession session = createUserSession("export_user", "");
        String url = "/api/statistics/posts/export_post/export";

        mockMvc.perform(get(url).session(session).param("format", "pdf"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(url).session(session).param("format", "csv"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().string(containsString("comment_id,")))
                .andExpect(content().string(containsString("\"sc_2\",\"bob\",")));
        mockMvc.perform(get(url).session(session).param("format", "json"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.postId").value("export_post"))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.comments", hasSize(2)));

        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM export_logs WHERE threads_user_id = ?", Integer.class, "export_user"));
    }

    @Test
    void shouldRequireUserSessionForStatistics() throws Exception {
        mockMvc.perform(get("/api/statistics/heatmap"))
                .andExpect(status().isUnauthorized());
    }
}
