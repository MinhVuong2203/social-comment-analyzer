package com.social.backend.dto;

import java.util.List;

/**
 * Dữ liệu Bản đồ nhiệt khung giờ (Thứ trong tuần × Giờ trong ngày)
 * thể hiện thời điểm bình luận độc hại xuất hiện nhiều.
 * Quy ước dayOfWeek: 0 = Thứ 2 ... 5 = Thứ 7, 6 = Chủ Nhật; hour: 0..23.
 */
public record TimeHeatmapResponse(
        String timezone,
        Integer daysApplied,
        String postId,
        long totalAnalyzed,
        long totalToxic,
        long totalHate,
        long totalNegative,
        double overallToxicPercent,
        long skippedInvalidTimestamp,
        long maxCellToxicCount,
        double maxCellToxicPercent,
        long maxCellNegativeCount,
        Insights insights,
        List<DaySummary> dailyTotals,
        List<HourSummary> hourlyTotals,
        List<HeatmapCell> cells
) {

    public record Insights(
            PeakSlot peakSlot,
            DaySummary peakDay,
            HourSummary peakHour
    ) {}

    public record PeakSlot(
            int dayOfWeek,
            int hour,
            long analyzedCount,
            long toxicCount,
            double toxicPercent
    ) {}

    public record DaySummary(
            int dayOfWeek,
            long analyzedCount,
            long toxicCount,
            long hateCount,
            long negativeCount,
            double toxicPercent
    ) {}

    public record HourSummary(
            int hour,
            long analyzedCount,
            long toxicCount,
            long hateCount,
            long negativeCount,
            double toxicPercent
    ) {}

    public record HeatmapCell(
            int dayOfWeek,
            int hour,
            long analyzedCount,
            long toxicCount,
            double toxicPercent,
            long hateCount,
            long negativeCount,
            long positiveCount,
            long neutralCount,
            List<SampleComment> sampleToxicComments
    ) {}

    public record SampleComment(
            String commentId,
            String postId,
            String username,
            String text,
            String timestamp,
            String hateSpeechLabel,
            String sentimentLabel
    ) {}
}
