package com.social.backend.service;

import com.social.backend.dto.TimeHeatmapResponse;
import com.social.backend.dto.TimeHeatmapResponse.DaySummary;
import com.social.backend.dto.TimeHeatmapResponse.HeatmapCell;
import com.social.backend.dto.TimeHeatmapResponse.HourSummary;
import com.social.backend.dto.TimeHeatmapResponse.Insights;
import com.social.backend.dto.TimeHeatmapResponse.PeakSlot;
import com.social.backend.dto.TimeHeatmapResponse.SampleComment;
import com.social.backend.entity.Post;
import com.social.backend.repository.PostRepository;
import com.social.backend.repository.PredictionRepository;
import com.social.backend.repository.PredictionRepository.CommentPredictionTimeRow;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Tổng hợp bản đồ nhiệt khung giờ (7 thứ trong tuần × 24 giờ trong ngày)
 * dựa trên thời gian đăng bình luận (threads_timestamp) quy đổi về múi giờ người dùng.
 * Đọc trực tiếp từ DB (posts/comments/predictions), không gọi Threads API hay AI Service.
 */
@Service
public class TimeHeatmapService {

    public static final String DEFAULT_TIMEZONE = "Asia/Ho_Chi_Minh";
    static final int DAYS_IN_WEEK = 7;
    static final int HOURS_IN_DAY = 24;
    static final int MAX_SAMPLE_COMMENTS_PER_CELL = 3;
    static final int MAX_SAMPLE_TEXT_LENGTH = 220;

    private final PostRepository postRepository;
    private final PredictionRepository predictionRepository;

    public TimeHeatmapService(
            PostRepository postRepository,
            PredictionRepository predictionRepository
    ) {
        this.postRepository = postRepository;
        this.predictionRepository = predictionRepository;
    }

    public TimeHeatmapResponse getUserHeatmap(
            String threadsUserId,
            String timezoneRaw,
            Integer days,
            String postIdRaw
    ) {
        ZoneId zoneId = parseTimezone(timezoneRaw);
        if (days != null && days <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số ngày lọc phải lớn hơn 0");
        }

        String normalizedPostId = (postIdRaw == null || postIdRaw.isBlank()) ? null : postIdRaw.trim();
        List<String> postIds;
        if (normalizedPostId != null) {
            Post owned = postRepository.findByThreadsPostId(normalizedPostId)
                    .filter(p -> Objects.equals(p.getThreadsUserId(), threadsUserId))
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Không tìm thấy bài viết: " + normalizedPostId));
            postIds = List.of(owned.getThreadsPostId());
        } else {
            postIds = postRepository.findByThreadsUserIdOrderByCreatedAtDesc(threadsUserId).stream()
                    .map(Post::getThreadsPostId)
                    .filter(id -> id != null && !id.isBlank())
                    .distinct()
                    .toList();
        }

        if (postIds.isEmpty()) {
            return buildHeatmap(List.of(), zoneId, days, normalizedPostId, Instant.now());
        }

        List<CommentPredictionTimeRow> rows = predictionRepository.findTimeRowsByPostIds(postIds);
        return buildHeatmap(rows, zoneId, days, normalizedPostId, Instant.now());
    }

    static ZoneId parseTimezone(String raw) {
        if (raw == null || raw.isBlank()) {
            return ZoneId.of(DEFAULT_TIMEZONE);
        }
        try {
            return ZoneId.of(raw.trim());
        } catch (DateTimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Múi giờ không hợp lệ: " + raw);
        }
    }

    static TimeHeatmapResponse buildHeatmap(
            List<CommentPredictionTimeRow> rows,
            ZoneId zoneId,
            Integer days,
            String postId,
            Instant now
    ) {
        CellBucket[][] grid = new CellBucket[DAYS_IN_WEEK][HOURS_IN_DAY];
        long[] dayAnalyzed = new long[DAYS_IN_WEEK];
        long[] dayToxic = new long[DAYS_IN_WEEK];
        long[] dayHate = new long[DAYS_IN_WEEK];
        long[] dayNegative = new long[DAYS_IN_WEEK];

        long[] hourAnalyzed = new long[HOURS_IN_DAY];
        long[] hourToxic = new long[HOURS_IN_DAY];
        long[] hourHate = new long[HOURS_IN_DAY];
        long[] hourNegative = new long[HOURS_IN_DAY];

        Instant cutoff = days != null ? now.minus(Duration.ofDays(days)) : null;
        Set<String> seenCommentIds = new HashSet<>();

        long totalAnalyzed = 0;
        long totalToxic = 0;
        long totalHate = 0;
        long totalNegative = 0;
        long skippedInvalidTimestamp = 0;

        for (CommentPredictionTimeRow row : rows) {
            if (row == null) continue;
            if (row.getCommentId() != null && !seenCommentIds.add(row.getCommentId())) {
                continue;
            }

            Optional<Instant> parsedTime = StatisticsService.parseTimestamp(row.getThreadsTimestamp());
            if (parsedTime.isEmpty()) {
                skippedInvalidTimestamp++;
                continue;
            }

            Instant ts = parsedTime.get();
            if (cutoff != null && ts.isBefore(cutoff)) {
                continue;
            }

            ZonedDateTime zoned = ts.atZone(zoneId);
            int day = zoned.getDayOfWeek().getValue() - 1; // 0 = Thứ 2 .. 6 = Chủ Nhật
            int hour = zoned.getHour();                    // 0..23

            CellBucket bucket = grid[day][hour];
            if (bucket == null) {
                bucket = new CellBucket();
                grid[day][hour] = bucket;
            }

            boolean isToxic = "TOXIC".equalsIgnoreCase(row.getToxicityLabel());
            boolean isHate = "HATE".equalsIgnoreCase(row.getHateSpeechLabel());
            boolean isPositive = "POSITIVE".equalsIgnoreCase(row.getSentimentLabel());
            boolean isNegative = "NEGATIVE".equalsIgnoreCase(row.getSentimentLabel());

            bucket.analyzed++;
            dayAnalyzed[day]++;
            hourAnalyzed[hour]++;
            totalAnalyzed++;

            if (isToxic) {
                bucket.toxic++;
                dayToxic[day]++;
                hourToxic[hour]++;
                totalToxic++;
                bucket.toxicSamples.add(new TimedSample(
                        ts,
                        new SampleComment(
                                row.getCommentId(),
                                row.getPostId(),
                                row.getUsername() != null ? row.getUsername() : "",
                                truncateText(row.getText()),
                                row.getThreadsTimestamp(),
                                row.getHateSpeechLabel() != null ? row.getHateSpeechLabel() : "CLEAN",
                                row.getSentimentLabel() != null ? row.getSentimentLabel() : "NEUTRAL"
                        )
                ));
            }
            if (isHate) {
                bucket.hate++;
                dayHate[day]++;
                hourHate[hour]++;
                totalHate++;
            }
            if (isPositive) {
                bucket.positive++;
            } else if (isNegative) {
                bucket.negative++;
                dayNegative[day]++;
                hourNegative[hour]++;
                totalNegative++;
            } else {
                bucket.neutral++;
            }
        }

        List<DaySummary> dailyTotals = new ArrayList<>(DAYS_IN_WEEK);
        for (int d = 0; d < DAYS_IN_WEEK; d++) {
            dailyTotals.add(new DaySummary(
                    d,
                    dayAnalyzed[d],
                    dayToxic[d],
                    dayHate[d],
                    dayNegative[d],
                    percent(dayToxic[d], dayAnalyzed[d])
            ));
        }

        List<HourSummary> hourlyTotals = new ArrayList<>(HOURS_IN_DAY);
        for (int h = 0; h < HOURS_IN_DAY; h++) {
            hourlyTotals.add(new HourSummary(
                    h,
                    hourAnalyzed[h],
                    hourToxic[h],
                    hourHate[h],
                    hourNegative[h],
                    percent(hourToxic[h], hourAnalyzed[h])
            ));
        }

        List<HeatmapCell> cells = new ArrayList<>();
        long maxCellToxicCount = 0;
        double maxCellToxicPercent = 0.0;
        long maxCellNegativeCount = 0;

        for (int d = 0; d < DAYS_IN_WEEK; d++) {
            for (int h = 0; h < HOURS_IN_DAY; h++) {
                CellBucket b = grid[d][h];
                if (b == null || b.analyzed <= 0) continue;

                double toxicPct = percent(b.toxic, b.analyzed);
                if (b.toxic > maxCellToxicCount) maxCellToxicCount = b.toxic;
                if (toxicPct > maxCellToxicPercent) maxCellToxicPercent = toxicPct;
                if (b.negative > maxCellNegativeCount) maxCellNegativeCount = b.negative;

                List<SampleComment> samples = b.toxicSamples.stream()
                        .sorted(Comparator.comparing(TimedSample::timestamp).reversed()
                                .thenComparing(s -> s.comment().commentId() != null ? s.comment().commentId() : ""))
                        .limit(MAX_SAMPLE_COMMENTS_PER_CELL)
                        .map(TimedSample::comment)
                        .toList();

                cells.add(new HeatmapCell(
                        d,
                        h,
                        b.analyzed,
                        b.toxic,
                        toxicPct,
                        b.hate,
                        b.negative,
                        b.positive,
                        b.neutral,
                        samples
                ));
            }
        }

        PeakSlot peakSlot = cells.stream()
                .filter(c -> c.toxicCount() > 0)
                .min(Comparator.comparingLong(HeatmapCell::toxicCount).reversed()
                        .thenComparing(Comparator.comparingDouble(HeatmapCell::toxicPercent).reversed())
                        .thenComparing(Comparator.comparingLong(HeatmapCell::analyzedCount).reversed())
                        .thenComparingInt(HeatmapCell::dayOfWeek)
                        .thenComparingInt(HeatmapCell::hour))
                .map(c -> new PeakSlot(c.dayOfWeek(), c.hour(), c.analyzedCount(), c.toxicCount(), c.toxicPercent()))
                .orElse(null);

        DaySummary peakDay = dailyTotals.stream()
                .filter(d -> d.toxicCount() > 0)
                .min(Comparator.comparingLong(DaySummary::toxicCount).reversed()
                        .thenComparing(Comparator.comparingDouble(DaySummary::toxicPercent).reversed())
                        .thenComparing(Comparator.comparingLong(DaySummary::analyzedCount).reversed())
                        .thenComparingInt(DaySummary::dayOfWeek))
                .orElse(null);

        HourSummary peakHour = hourlyTotals.stream()
                .filter(h -> h.toxicCount() > 0)
                .min(Comparator.comparingLong(HourSummary::toxicCount).reversed()
                        .thenComparing(Comparator.comparingDouble(HourSummary::toxicPercent).reversed())
                        .thenComparing(Comparator.comparingLong(HourSummary::analyzedCount).reversed())
                        .thenComparingInt(HourSummary::hour))
                .orElse(null);

        return new TimeHeatmapResponse(
                zoneId.getId(),
                days,
                postId,
                totalAnalyzed,
                totalToxic,
                totalHate,
                totalNegative,
                percent(totalToxic, totalAnalyzed),
                skippedInvalidTimestamp,
                maxCellToxicCount,
                maxCellToxicPercent,
                maxCellNegativeCount,
                new Insights(peakSlot, peakDay, peakHour),
                List.copyOf(dailyTotals),
                List.copyOf(hourlyTotals),
                List.copyOf(cells)
        );
    }

    private static double percent(long part, long total) {
        if (total <= 0) return 0.0;
        double rounded = Math.round((part * 1000.0) / total) / 10.0;
        return rounded == 0.0 ? 0.0 : rounded;
    }

    private static String truncateText(String text) {
        if (text == null) return "";
        String cleaned = text.trim();
        if (cleaned.length() <= MAX_SAMPLE_TEXT_LENGTH) return cleaned;
        return cleaned.substring(0, MAX_SAMPLE_TEXT_LENGTH).trim() + "...";
    }

    private record TimedSample(Instant timestamp, SampleComment comment) {}

    private static final class CellBucket {
        long analyzed;
        long toxic;
        long hate;
        long negative;
        long positive;
        long neutral;
        final List<TimedSample> toxicSamples = new ArrayList<>();
    }
}
