package com.social.backend.controller;

import com.social.backend.dto.PostComparisonResponse;
import com.social.backend.dto.PostComparisonResponse.ControversyLevel;
import com.social.backend.dto.PostComparisonResponse.Highlights;
import com.social.backend.dto.PostComparisonResponse.PostComparisonItem;
import com.social.backend.dto.StatisticsResponse;
import com.social.backend.dto.StatisticsResponse.Keyword;
import com.social.backend.dto.StatisticsResponse.LabelCount;
import com.social.backend.dto.StatisticsResponse.Status;
import com.social.backend.dto.StatisticsResponse.Trend;
import com.social.backend.dto.StatisticsResponse.TrendPoint;
import com.social.backend.dto.TimeHeatmapResponse;
import com.social.backend.dto.TimeHeatmapResponse.DaySummary;
import com.social.backend.dto.TimeHeatmapResponse.HeatmapCell;
import com.social.backend.dto.TimeHeatmapResponse.HourSummary;
import com.social.backend.dto.TimeHeatmapResponse.Insights;
import com.social.backend.dto.TimeHeatmapResponse.PeakSlot;
import com.social.backend.dto.TimeHeatmapResponse.SampleComment;
import com.social.backend.service.PostComparisonService;
import com.social.backend.service.StatisticsExportService;
import com.social.backend.service.StatisticsExportService.Format;
import com.social.backend.service.StatisticsService;
import com.social.backend.service.TimeHeatmapService;
import com.social.backend.service.UserLimitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
@DisplayName("Unit Tests - StatisticsController (API trang Thống kê)")
class StatisticsControllerTest {

    private static final String STATS_URL = "/api/statistics/posts/{postId}";
    private static final String EXPORT_URL = STATS_URL + "/export";
    private static final String COMPARE_URL = "/api/statistics/compare";
    private static final String HEATMAP_URL = "/api/statistics/heatmap";
    private static final byte[] FILE = "noi-dung".getBytes(StandardCharsets.UTF_8);

    private MockMvc mockMvc;

    @Mock
    private StatisticsService statisticsService;

    @Mock
    private StatisticsExportService statisticsExportService;

    @Mock
    private PostComparisonService postComparisonService;

    @Mock
    private TimeHeatmapService timeHeatmapService;

    @Mock
    private UserLimitService userLimitService;

    @InjectMocks
    private StatisticsController statisticsController;

    private MockHttpSession userSession;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(statisticsController).build();
        userSession = new MockHttpSession();
        userSession.setAttribute("threads_user_id", "u1");
        userSession.setAttribute("threads_access_token", "token");
        lenient().when(userLimitService.canExport(any())).thenReturn(true);
    }

    private static StatisticsResponse sampleResponse(boolean repliesSynced) {
        return new StatisticsResponse(
                "p1", Status.FINALIZED, repliesSynced, 4, 4, 100.0, 1,
                new LabelCount(1, 25.0),
                new LabelCount(1, 25.0),
                new LabelCount(2, 50.0),
                new LabelCount(1, 25.0),
                new LabelCount(1, 25.0),
                new Trend(true, 0, List.of(new TrendPoint(0, 1, 0))),
                List.of(new Keyword("công nghệ", 2, "POSITIVE"))
        );
    }

    @Test
    @DisplayName("ST-API-001: Lấy thống kê khi chưa đăng nhập trả 401")
    void shouldRejectStatisticsWithoutLogin() throws Exception {
        mockMvc.perform(get(STATS_URL, "p1"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(statisticsService);
    }

    @Test
    @DisplayName("ST-API-002: Lấy thống kê thành công, truyền đúng user và token xuống service")
    void shouldReturnStatisticsForLoggedInUser() throws Exception {
        when(statisticsService.getStatistics("p1", "u1", "token")).thenReturn(sampleResponse(true));

        mockMvc.perform(get(STATS_URL, "p1").session(userSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.postId").value("p1"))
                .andExpect(jsonPath("$.status").value("FINALIZED"))
                .andExpect(jsonPath("$.repliesSynced").value(true))
                .andExpect(jsonPath("$.totalReplies").value(4))
                .andExpect(jsonPath("$.analyzedPercent").value(100.0))
                .andExpect(jsonPath("$.toxic.count").value(1))
                .andExpect(jsonPath("$.hate.percent").value(25.0))
                .andExpect(jsonPath("$.positive.count").value(2))
                .andExpect(jsonPath("$.trend.startsAtPost").value(true))
                .andExpect(jsonPath("$.trend.points[0].toxic").value(1))
                .andExpect(jsonPath("$.keywords[0].term").value("công nghệ"))
                .andExpect(jsonPath("$.keywords[0].sentiment").value("POSITIVE"));
    }

    @Test
    @DisplayName("ST-API-003: Session không có access token vẫn trả dữ liệu đã lưu, repliesSynced=false")
    void shouldReturnStoredStatisticsWhenSessionHasNoToken() throws Exception {
        MockHttpSession noToken = new MockHttpSession();
        noToken.setAttribute("threads_user_id", "u1");
        when(statisticsService.getStatistics(eq("p1"), eq("u1"), isNull())).thenReturn(sampleResponse(false));

        mockMvc.perform(get(STATS_URL, "p1").session(noToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repliesSynced").value(false));
    }

    @Test
    @DisplayName("ST-API-004: Bài viết không tồn tại hoặc của người khác trả 404")
    void shouldReturnNotFoundForMissingOrForeignPost() throws Exception {
        when(statisticsService.getStatistics("p2", "u1", "token"))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài viết: p2"));

        mockMvc.perform(get(STATS_URL, "p2").session(userSession))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("ST-API-005: Gọi API thống kê bằng POST trả 405")
    void shouldRejectPostMethodOnStatistics() throws Exception {
        mockMvc.perform(post(STATS_URL, "p1").session(userSession))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    @DisplayName("ST-API-006: Xuất CSV trả file đính kèm đúng định dạng")
    void shouldExportCsvAsAttachment() throws Exception {
        when(statisticsExportService.export("p1", "u1", Format.CSV)).thenReturn(FILE);

        mockMvc.perform(get(EXPORT_URL, "p1").param("format", "csv").session(userSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("attachment; filename=\"thong-ke-p1.csv\"")))
                .andExpect(content().bytes(FILE));
    }

    @Test
    @DisplayName("ST-API-007: Xuất JSON trả Content-Type application/json")
    void shouldExportJson() throws Exception {
        when(statisticsExportService.export("p1", "u1", Format.JSON)).thenReturn(FILE);

        mockMvc.perform(get(EXPORT_URL, "p1").param("format", "json").session(userSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("thong-ke-p1.json")));
    }

    @Test
    @DisplayName("ST-API-008: Xuất XLSX, tham số format không phân biệt hoa thường")
    void shouldExportXlsxWithUppercaseFormat() throws Exception {
        when(statisticsExportService.export("p1", "u1", Format.XLSX)).thenReturn(FILE);

        mockMvc.perform(get(EXPORT_URL, "p1").param("format", "XLSX").session(userSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("thong-ke-p1.xlsx")));
    }

    @Test
    @DisplayName("ST-API-009: Xuất báo cáo khi chưa đăng nhập trả 401")
    void shouldRejectExportWithoutLogin() throws Exception {
        mockMvc.perform(get(EXPORT_URL, "p1").param("format", "csv"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(statisticsExportService);
    }

    @Test
    @DisplayName("ST-API-010: Định dạng không hỗ trợ trả 400 và không tạo file")
    void shouldRejectUnsupportedExportFormat() throws Exception {
        mockMvc.perform(get(EXPORT_URL, "p1").param("format", "pdf").session(userSession))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(statisticsExportService);
    }

    @Test
    @DisplayName("ST-API-011: Thiếu tham số format trả 400")
    void shouldRejectExportWithoutFormat() throws Exception {
        mockMvc.perform(get(EXPORT_URL, "p1").session(userSession))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(statisticsExportService);
    }

    @Test
    @DisplayName("ST-API-012: Xuất báo cáo của bài không thuộc người dùng trả 404")
    void shouldReturnNotFoundWhenExportingForeignPost() throws Exception {
        when(statisticsExportService.export(any(), any(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài viết"));

        mockMvc.perform(get(EXPORT_URL, "p2").param("format", "csv").session(userSession))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("ST-API-013: Tên file loại bỏ ký tự đặc biệt của postId, chống chèn header")
    void shouldSanitizeFilename() throws Exception {
        String postId = "p-1_x.\"y";
        when(statisticsExportService.export(postId, "u1", Format.CSV)).thenReturn(FILE);

        mockMvc.perform(get(EXPORT_URL, postId).param("format", "csv").session(userSession))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("filename=\"thong-ke-p-1_xy.csv\"")));

        verify(statisticsExportService).export(postId, "u1", Format.CSV);
    }

    @Test
    @DisplayName("ST-API-014: So sánh bài viết khi chưa đăng nhập trả 401")
    void shouldRejectCompareWithoutLogin() throws Exception {
        mockMvc.perform(get(COMPARE_URL))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(postComparisonService);
    }

    @Test
    @DisplayName("ST-API-015: So sánh bài viết trả JSON đúng cấu trúc và truyền đúng tham số lọc/sắp xếp")
    void shouldReturnPostComparisonForLoggedInUser() throws Exception {
        PostComparisonItem item = new PostComparisonItem(
                "p1", "Bài viết gây tranh cãi", "https://www.threads.net/@u1/post/p1",
                "TEXT_POST", "2026-04-05T10:00:00+0000",
                42, 40, 10, 25.0, 2, 5.0,
                18, 45.0, 5, 12.5, 17, 42.5,
                2.5, 85.0, 75.6, ControversyLevel.HIGH, false
        );
        PostComparisonResponse response = new PostComparisonResponse(
                5, 3, 2, 5, 5.0,
                new Highlights(item, item, item, null),
                List.of(item)
        );
        when(postComparisonService.compareUserPosts("u1", "toxic", "desc", 5)).thenReturn(response);

        mockMvc.perform(get(COMPARE_URL)
                        .param("sortBy", "toxic")
                        .param("order", "desc")
                        .param("minComments", "5")
                        .session(userSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.totalPosts").value(5))
                .andExpect(jsonPath("$.analyzedPosts").value(3))
                .andExpect(jsonPath("$.unanalyzedPosts").value(2))
                .andExpect(jsonPath("$.highlights.mostControversial.postId").value("p1"))
                .andExpect(jsonPath("$.items[0].controversyScore").value(75.6))
                .andExpect(jsonPath("$.items[0].controversyLevel").value("HIGH"))
                .andExpect(jsonPath("$.items[0].toxicPercent").value(25.0))
                .andExpect(jsonPath("$.items[0].netSentiment").value(2.5));
    }

    @Test
    @DisplayName("ST-API-016: Tham số sortBy không hợp lệ trả 400")
    void shouldRejectInvalidCompareParameters() throws Exception {
        when(postComparisonService.compareUserPosts("u1", "bad", "desc", 0))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tiêu chí sắp xếp không hỗ trợ"));

        mockMvc.perform(get(COMPARE_URL).param("sortBy", "bad").session(userSession))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("ST-API-017: Lấy bản đồ nhiệt khung giờ khi chưa đăng nhập trả 401")
    void shouldRejectHeatmapWithoutLogin() throws Exception {
        mockMvc.perform(get(HEATMAP_URL))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(timeHeatmapService);
    }

    @Test
    @DisplayName("ST-API-018: Lấy bản đồ nhiệt khung giờ trả JSON đúng schema và truyền đúng tz, days, postId")
    void shouldReturnTimeHeatmapForLoggedInUser() throws Exception {
        HeatmapCell cell = new HeatmapCell(
                4, 21, 20, 10, 50.0, 2, 12, 4, 4,
                List.of(new SampleComment("c1", "p1", "tester", "nội dung độc hại", "2026-04-03T14:15:00+0000", "OFFENSIVE", "NEGATIVE"))
        );
        TimeHeatmapResponse response = new TimeHeatmapResponse(
                "Asia/Ho_Chi_Minh", 30, "p1",
                20, 10, 2, 12, 50.0, 1,
                10, 50.0, 12,
                new Insights(
                        new PeakSlot(4, 21, 20, 10, 50.0),
                        new DaySummary(4, 20, 10, 2, 12, 50.0),
                        new HourSummary(21, 20, 10, 2, 12, 50.0)
                ),
                List.of(new DaySummary(4, 20, 10, 2, 12, 50.0)),
                List.of(new HourSummary(21, 20, 10, 2, 12, 50.0)),
                List.of(cell)
        );
        when(timeHeatmapService.getUserHeatmap("u1", "Asia/Ho_Chi_Minh", 30, "p1")).thenReturn(response);

        mockMvc.perform(get(HEATMAP_URL)
                        .param("tz", "Asia/Ho_Chi_Minh")
                        .param("days", "30")
                        .param("postId", "p1")
                        .session(userSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.timezone").value("Asia/Ho_Chi_Minh"))
                .andExpect(jsonPath("$.totalToxic").value(10))
                .andExpect(jsonPath("$.insights.peakSlot.dayOfWeek").value(4))
                .andExpect(jsonPath("$.insights.peakSlot.hour").value(21))
                .andExpect(jsonPath("$.cells[0].toxicPercent").value(50.0))
                .andExpect(jsonPath("$.cells[0].sampleToxicComments[0].commentId").value("c1"));
    }

    @Test
    @DisplayName("ST-API-019: Múi giờ không hợp lệ trên bản đồ nhiệt trả 400")
    void shouldRejectInvalidHeatmapTimezone() throws Exception {
        when(timeHeatmapService.getUserHeatmap("u1", "Invalid/Zone", null, null))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Múi giờ không hợp lệ"));

        mockMvc.perform(get(HEATMAP_URL).param("tz", "Invalid/Zone").session(userSession))
                .andExpect(status().isBadRequest());
    }
}
