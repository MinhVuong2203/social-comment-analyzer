package com.social.backend.integration;

import com.social.backend.entity.Comment;
import com.social.backend.entity.Post;
import com.social.backend.entity.Prediction;
import com.social.backend.entity.User;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;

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
}
