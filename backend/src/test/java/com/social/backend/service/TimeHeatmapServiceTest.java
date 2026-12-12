package com.social.backend.service;

import com.social.backend.dto.TimeHeatmapResponse;
import com.social.backend.dto.TimeHeatmapResponse.HeatmapCell;
import com.social.backend.entity.Post;
import com.social.backend.repository.PostRepository;
import com.social.backend.repository.PredictionRepository;
import com.social.backend.repository.PredictionRepository.CommentPredictionTimeRow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Unit Tests - TimeHeatmapService (Bản đồ nhiệt khung giờ độc hại)")
class TimeHeatmapServiceTest {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Instant NOW = Instant.parse("2026-04-10T12:00:00Z");

    @Mock
    private PostRepository postRepository;

    @Mock
    private PredictionRepository predictionRepository;

    @InjectMocks
    private TimeHeatmapService timeHeatmapService;

    private static CommentPredictionTimeRow row(
            String commentId,
            String postId,
            String username,
            String text,
            String timestamp,
            String toxicity,
            String hate,
            String sentiment
    ) {
        return new CommentPredictionTimeRow() {
            @Override public String getCommentId() { return commentId; }
            @Override public String getPostId() { return postId; }
            @Override public String getUsername() { return username; }
            @Override public String getText() { return text; }
            @Override public String getThreadsTimestamp() { return timestamp; }
            @Override public String getToxicityLabel() { return toxicity; }
            @Override public String getHateSpeechLabel() { return hate; }
            @Override public String getSentimentLabel() { return sentiment; }
        };
    }

    @Test
    @DisplayName("HM-SV-001: User chưa có bài viết trả về khung trống 7 ngày × 24 giờ và không gọi query IN rỗng")
    void shouldReturnEmptyHeatmapWhenUserHasNoPosts() {
        when(postRepository.findByThreadsUserIdOrderByCreatedAtDesc("u1")).thenReturn(List.of());

        TimeHeatmapResponse res = timeHeatmapService.getUserHeatmap("u1", null, null, null);

        assertEquals("Asia/Ho_Chi_Minh", res.timezone());
        assertEquals(0, res.totalAnalyzed());
        assertEquals(0, res.totalToxic());
        assertEquals(7, res.dailyTotals().size());
        assertEquals(24, res.hourlyTotals().size());
        assertTrue(res.cells().isEmpty());
        assertNull(res.insights().peakSlot());
        assertNull(res.insights().peakDay());
        assertNull(res.insights().peakHour());
        verify(predictionRepository, never()).findTimeRowsByPostIds(anyCollection());
    }

    @Test
    @DisplayName("HM-SV-002: Quy đổi chính xác UTC sang Asia/Ho_Chi_Minh kể cả trường hợp vượt nửa đêm sang thứ khác")
    void shouldConvertUtcToLocalDayAndHourIncludingMidnightRollover() {
        // 2026-04-04 là Thứ 7; 18:30 UTC -> 01:30 sáng Chủ Nhật (dayOfWeek = 6, hour = 1) giờ VN (+7)
        // 2026-04-03 là Thứ 6; 14:15 UTC -> 21:15 tối Thứ 6 (dayOfWeek = 4, hour = 21) giờ VN (+7)
        List<CommentPredictionTimeRow> rows = List.of(
                row("c1", "p1", "a", "Bình luận khuya", "2026-04-04T18:30:00+0000", "TOXIC", "HATE", "NEGATIVE"),
                row("c2", "p1", "b", "Bình luận tối T6 1", "2026-04-03T14:15:00+0000", "TOXIC", "OFFENSIVE", "NEGATIVE"),
                row("c3", "p1", "c", "Bình luận tối T6 2", "2026-04-03T14:45:00+0000", "TOXIC", "CLEAN", "NEGATIVE"),
                row("c4", "p1", "d", "Bình luận tối T6 3", "2026-04-03T14:50:00+0000", "NON-TOXIC", "CLEAN", "POSITIVE")
        );

        TimeHeatmapResponse res = TimeHeatmapService.buildHeatmap(rows, VN_ZONE, null, null, NOW);

        assertEquals(4, res.totalAnalyzed());
        assertEquals(3, res.totalToxic());
        assertEquals(1, res.totalHate());
        assertEquals(3, res.totalNegative());
        assertEquals(75.0, res.overallToxicPercent());

        // Kiểm tra ô Thứ 6 21h (dayOfWeek = 4, hour = 21)
        HeatmapCell fri21 = res.cells().stream()
                .filter(c -> c.dayOfWeek() == 4 && c.hour() == 21)
                .findFirst().orElseThrow();
        assertEquals(3, fri21.analyzedCount());
        assertEquals(2, fri21.toxicCount());
        assertEquals(66.7, fri21.toxicPercent());
        assertEquals(1, fri21.positiveCount());
        assertEquals(2, fri21.negativeCount());

        // Kiểm tra ô Chủ Nhật 01h (dayOfWeek = 6, hour = 1) sau khi cộng +7h từ 18:30 UTC Thứ 7
        HeatmapCell sun01 = res.cells().stream()
                .filter(c -> c.dayOfWeek() == 6 && c.hour() == 1)
                .findFirst().orElseThrow();
        assertEquals(1, sun01.analyzedCount());
        assertEquals(1, sun01.toxicCount());
        assertEquals(100.0, sun01.toxicPercent());

        // Peak phải là Thứ 6 lúc 21h (2 toxic > 1 toxic)
        assertNotNull(res.insights().peakSlot());
        assertEquals(4, res.insights().peakSlot().dayOfWeek());
        assertEquals(21, res.insights().peakSlot().hour());
        assertEquals(2, res.insights().peakSlot().toxicCount());
        assertEquals(4, res.insights().peakDay().dayOfWeek());
        assertEquals(21, res.insights().peakHour().hour());
    }

    @Test
    @DisplayName("HM-SV-003: Giới hạn tối đa 3 bình luận toxic mẫu mỗi ô, ưu tiên mới nhất và cắt gọn text dài")
    void shouldCapAndSortSampleToxicCommentsPerCell() {
        String longText = "x".repeat(300);
        List<CommentPredictionTimeRow> rows = List.of(
                row("c1", "p1", "u1", "cũ nhất", "2026-04-06T03:01:00Z", "TOXIC", "CLEAN", "NEGATIVE"),
                row("c2", "p1", "u2", "thứ hai", "2026-04-06T03:10:00Z", "TOXIC", "CLEAN", "NEGATIVE"),
                row("c3", "p1", "u3", "thứ ba", "2026-04-06T03:20:00Z", "TOXIC", "HATE", "NEGATIVE"),
                row("c4", "p1", "u4", longText, "2026-04-06T03:55:00Z", "TOXIC", "HATE", "NEGATIVE")
        );

        TimeHeatmapResponse res = TimeHeatmapService.buildHeatmap(rows, VN_ZONE, null, null, NOW);
        HeatmapCell cell = res.cells().get(0);

        assertEquals(4, cell.toxicCount());
        assertEquals(TimeHeatmapService.MAX_SAMPLE_COMMENTS_PER_CELL, cell.sampleToxicComments().size());
        assertEquals("c4", cell.sampleToxicComments().get(0).commentId());
        assertEquals("c3", cell.sampleToxicComments().get(1).commentId());
        assertEquals("c2", cell.sampleToxicComments().get(2).commentId());
        assertTrue(cell.sampleToxicComments().get(0).text().endsWith("..."));
        assertTrue(cell.sampleToxicComments().get(0).text().length() <= TimeHeatmapService.MAX_SAMPLE_TEXT_LENGTH + 3);
    }

    @Test
    @DisplayName("HM-SV-004: Lọc theo số ngày (days), đếm timestamp lỗi và khử trùng lặp commentId")
    void shouldFilterByDaysCountInvalidTimestampsAndDeduplicate() {
        List<CommentPredictionTimeRow> rows = List.of(
                row("recent", "p1", "u1", "trong 7 ngày", "2026-04-08T10:00:00Z", "TOXIC", "CLEAN", "NEGATIVE"),
                row("recent", "p1", "u1", "bản trùng", "2026-04-08T10:00:00Z", "TOXIC", "CLEAN", "NEGATIVE"),
                row("old", "p1", "u2", "quá hạn 7 ngày", "2026-03-01T10:00:00Z", "TOXIC", "CLEAN", "NEGATIVE"),
                row("bad-time", "p1", "u3", "lỗi thời gian", "không-hợp-lệ", "TOXIC", "CLEAN", "NEGATIVE"),
                row("null-time", "p1", "u4", "thiếu thời gian", null, "NON-TOXIC", "CLEAN", "NEUTRAL")
        );

        TimeHeatmapResponse res = TimeHeatmapService.buildHeatmap(rows, VN_ZONE, 7, null, NOW);

        assertEquals(1, res.totalAnalyzed());
        assertEquals(1, res.totalToxic());
        assertEquals(2, res.skippedInvalidTimestamp());
        assertEquals(7, res.daysApplied());
    }

    @Test
    @DisplayName("HM-SV-005: Không có bình luận toxic thì insights trả về null nhưng vẫn giữ dữ liệu negative/neutral")
    void shouldReturnNullPeakInsightsWhenNoToxicComments() {
        List<CommentPredictionTimeRow> rows = List.of(
                row("c1", "p1", "u1", "hơi buồn", "2026-04-08T10:00:00Z", "NON-TOXIC", "CLEAN", "NEGATIVE"),
                row("c2", "p1", "u2", "ok", "2026-04-08T10:15:00Z", "NON-TOXIC", "CLEAN", "NEUTRAL")
        );

        TimeHeatmapResponse res = TimeHeatmapService.buildHeatmap(rows, VN_ZONE, null, null, NOW);

        assertEquals(2, res.totalAnalyzed());
        assertEquals(0, res.totalToxic());
        assertEquals(1, res.totalNegative());
        assertEquals(1, res.maxCellNegativeCount());
        assertNull(res.insights().peakSlot());
        assertNull(res.insights().peakDay());
        assertNull(res.insights().peakHour());
        assertEquals(1, res.cells().size());
        assertTrue(res.cells().get(0).sampleToxicComments().isEmpty());
    }

    @Test
    @DisplayName("HM-SV-006: Lọc theo postId của người khác hoặc không tồn tại trả 404 và không đọc predictions")
    void shouldRejectForeignOrMissingPostId() {
        Post foreign = Post.builder().threadsPostId("p-other").threadsUserId("other-user").build();
        when(postRepository.findByThreadsPostId("p-other")).thenReturn(Optional.of(foreign));

        ResponseStatusException err = assertThrows(ResponseStatusException.class,
                () -> timeHeatmapService.getUserHeatmap("u1", "Asia/Ho_Chi_Minh", 30, "p-other"));

        assertEquals(HttpStatus.NOT_FOUND, err.getStatusCode());
        verify(predictionRepository, never()).findTimeRowsByPostIds(anyCollection());
    }

    @Test
    @DisplayName("HM-SV-007: Lọc theo postId hợp lệ của chính chủ truy vấn đúng bài viết đó")
    void shouldQuerySingleOwnedPostWhenPostIdProvided() {
        Post owned = Post.builder().threadsPostId("p1").threadsUserId("u1").build();
        when(postRepository.findByThreadsPostId("p1")).thenReturn(Optional.of(owned));
        when(predictionRepository.findTimeRowsByPostIds(List.of("p1"))).thenReturn(List.of(
                row("c1", "p1", "u1", "test", "2026-04-08T12:00:00Z", "TOXIC", "CLEAN", "NEGATIVE")
        ));

        TimeHeatmapResponse res = timeHeatmapService.getUserHeatmap("u1", "Asia/Ho_Chi_Minh", null, "p1");

        assertEquals("p1", res.postId());
        assertEquals(1, res.totalToxic());
        verify(predictionRepository).findTimeRowsByPostIds(List.of("p1"));
    }

    @Test
    @DisplayName("HM-SV-008: Múi giờ không hợp lệ hoặc days <= 0 trả 400")
    void shouldRejectInvalidTimezoneOrDays() {
        ResponseStatusException badTz = assertThrows(ResponseStatusException.class,
                () -> timeHeatmapService.getUserHeatmap("u1", "Mars/Olympus", null, null));
        assertEquals(HttpStatus.BAD_REQUEST, badTz.getStatusCode());

        ResponseStatusException badDays = assertThrows(ResponseStatusException.class,
                () -> timeHeatmapService.getUserHeatmap("u1", "Asia/Ho_Chi_Minh", 0, null));
        assertEquals(HttpStatus.BAD_REQUEST, badDays.getStatusCode());
    }
}
