package com.social.backend.controller;

import com.social.backend.dto.PostComparisonResponse;
import com.social.backend.dto.StatisticsResponse;
import com.social.backend.dto.TimeHeatmapResponse;
import com.social.backend.service.PostComparisonService;
import com.social.backend.service.StatisticsExportService;
import com.social.backend.service.StatisticsService;
import com.social.backend.service.TimeHeatmapService;
import com.social.backend.service.UserLimitService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/statistics")
public class StatisticsController {

    private final StatisticsService statisticsService;
    private final StatisticsExportService statisticsExportService;
    private final PostComparisonService postComparisonService;
    private final TimeHeatmapService timeHeatmapService;
    private final UserLimitService userLimitService;

    public StatisticsController(
            StatisticsService statisticsService,
            StatisticsExportService statisticsExportService,
            PostComparisonService postComparisonService,
            TimeHeatmapService timeHeatmapService,
            UserLimitService userLimitService
    ) {
        this.statisticsService = statisticsService;
        this.statisticsExportService = statisticsExportService;
        this.postComparisonService = postComparisonService;
        this.timeHeatmapService = timeHeatmapService;
        this.userLimitService = userLimitService;
    }

    /**
     * Bản đồ nhiệt khung giờ (7 thứ × 24 giờ) của bình luận độc hại
     * GET /api/statistics/heatmap?tz=Asia/Ho_Chi_Minh&days=30&postId=...
     */
    @GetMapping("/heatmap")
    public ResponseEntity<TimeHeatmapResponse> getTimeHeatmap(
            @RequestParam(required = false, defaultValue = TimeHeatmapService.DEFAULT_TIMEZONE) String tz,
            @RequestParam(required = false) Integer days,
            @RequestParam(required = false) String postId,
            HttpSession session
    ) {
        String userId = requireUserId(session);
        return ResponseEntity.ok(timeHeatmapService.getUserHeatmap(userId, tz, days, postId));
    }

    /**
     * So sánh và xếp hạng các bài viết đã phân tích của người dùng
     * GET /api/statistics/compare?sortBy=controversy&order=desc&minComments=0
     */
    @GetMapping("/compare")
    public ResponseEntity<PostComparisonResponse> comparePosts(
            @RequestParam(required = false, defaultValue = "controversy") String sortBy,
            @RequestParam(required = false, defaultValue = "desc") String order,
            @RequestParam(required = false, defaultValue = "0") Integer minComments,
            HttpSession session
    ) {
        String userId = requireUserId(session);
        return ResponseEntity.ok(postComparisonService.compareUserPosts(userId, sortBy, order, minComments));
    }

    /**
     * Dữ liệu trang Thống kê của một bài viết
     * GET /api/statistics/posts/{postId}
     */
    @GetMapping("/posts/{postId}")
    public ResponseEntity<StatisticsResponse> getStatistics(@PathVariable String postId, HttpSession session) {
        String userId = requireUserId(session);
        String accessToken = (String) session.getAttribute("threads_access_token");
        return ResponseEntity.ok(statisticsService.getStatistics(postId, userId, accessToken));
    }

    /**
     * Tải báo cáo của một bài viết
     * GET /api/statistics/posts/{postId}/export?format=csv|json|xlsx
     */
    @GetMapping("/posts/{postId}/export")
    public ResponseEntity<?> export(
            @PathVariable String postId,
            @RequestParam String format,
            HttpSession session
    ) {
        String userId = requireUserId(session);

        // Kiểm tra giới hạn xuất báo cáo hàng ngày (chỉ áp dụng non-VIP và non-Admin)
        if (!userLimitService.canExport(userId)) {
            int limit = userLimitService.getDailyExportLimit();
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of(
                "error", "QUOTA_EXCEEDED",
                "message", "Bạn đã đạt giới hạn " + limit + " lần xuất báo cáo trong ngày hôm nay. Nâng cấp VIP để xuất không giới hạn.",
                "limit", limit,
                "remaining", 0
            ));
        }

        StatisticsExportService.Format exportFormat = StatisticsExportService.Format.parse(format);
        byte[] file = statisticsExportService.export(postId, userId, exportFormat);

        // Ghi log xuất báo cáo
        userLimitService.logExport(userId, postId, format);

        String safePostId = postId.replaceAll("[^A-Za-z0-9_-]", "");
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename("thong-ke-" + safePostId + "." + exportFormat.extension())
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType(exportFormat.contentType()))
                .body(file);
    }

    private String requireUserId(HttpSession session) {
        String userId = (String) session.getAttribute("threads_user_id");
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
        }
        return userId;
    }
}
