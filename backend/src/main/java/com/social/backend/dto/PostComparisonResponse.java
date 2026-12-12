package com.social.backend.dto;

import java.util.List;

/**
 * Dữ liệu so sánh và xếp hạng giữa các bài viết của người dùng theo:
 * tỉ lệ toxic, net sentiment và điểm tranh cãi (controversy score).
 */
public record PostComparisonResponse(
        int totalPosts,
        int analyzedPosts,
        int unanalyzedPosts,
        int minCommentsApplied,
        double controversySmoothingK,
        Highlights highlights,
        List<PostComparisonItem> items
) {

    public record Highlights(
            PostComparisonItem mostControversial,
            PostComparisonItem mostToxic,
            PostComparisonItem mostPositive,
            PostComparisonItem mostNegative
    ) {}

    public record PostComparisonItem(
            String postId,
            String text,
            String permalink,
            String mediaType,
            String timestamp,
            long totalReplies,
            long analyzedReplies,
            long toxicCount,
            double toxicPercent,
            long hateCount,
            double hatePercent,
            long positiveCount,
            double positivePercent,
            long neutralCount,
            double neutralPercent,
            long negativeCount,
            double negativePercent,
            double netSentiment,
            double rawControversyScore,
            double controversyScore,
            ControversyLevel controversyLevel,
            boolean lowSample
    ) {}

    public enum ControversyLevel {
        HIGH,
        MEDIUM,
        LOW
    }
}
