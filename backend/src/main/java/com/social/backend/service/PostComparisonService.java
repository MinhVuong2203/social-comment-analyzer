package com.social.backend.service;

import com.social.backend.dto.PostComparisonResponse;
import com.social.backend.dto.PostComparisonResponse.ControversyLevel;
import com.social.backend.dto.PostComparisonResponse.Highlights;
import com.social.backend.dto.PostComparisonResponse.PostComparisonItem;
import com.social.backend.entity.Post;
import com.social.backend.repository.CommentRepository;
import com.social.backend.repository.CommentRepository.PostCommentCount;
import com.social.backend.repository.PostRepository;
import com.social.backend.repository.PredictionRepository;
import com.social.backend.repository.PredictionRepository.PostPredictionSummary;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tổng hợp và xếp hạng các bài viết của một người dùng theo tỉ lệ toxic,
 * net sentiment và điểm tranh cãi (controversy score).
 * Đọc trực tiếp từ bảng posts/comments/predictions đã lưu, không gọi Threads API hay AI Service.
 */
@Service
public class PostComparisonService {

    /** Hệ số làm mượt cỡ mẫu giúp bài chỉ có 1-2 bình luận không xếp hạng #1 giả tạo. */
    public static final double CONTROVERSY_SMOOTHING_K = 5.0;
    public static final int LOW_SAMPLE_THRESHOLD = 5;
    static final double CONTROVERSY_HIGH_THRESHOLD = 60.0;
    static final double CONTROVERSY_MEDIUM_THRESHOLD = 30.0;

    public enum SortBy {
        CONTROVERSY,
        TOXIC,
        NET_SENTIMENT,
        REPLIES,
        NEWEST;

        public static SortBy parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return CONTROVERSY;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "controversy" -> CONTROVERSY;
                case "toxic" -> TOXIC;
                case "netsentiment", "net_sentiment", "sentiment" -> NET_SENTIMENT;
                case "replies", "comments" -> REPLIES;
                case "newest", "date", "timestamp" -> NEWEST;
                default -> throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Tiêu chí sắp xếp không hỗ trợ. Chọn controversy, toxic, netSentiment, replies hoặc newest"
                );
            };
        }
    }

    public enum SortOrder {
        DESC,
        ASC;

        public static SortOrder parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return DESC;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "desc" -> DESC;
                case "asc" -> ASC;
                default -> throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Thứ tự sắp xếp không hỗ trợ. Chọn desc hoặc asc"
                );
            };
        }
    }

    record AggregatedCounts(
            long analyzedReplies,
            long toxicCount,
            long hateCount,
            long positiveCount,
            long negativeCount
    ) {}

    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final PredictionRepository predictionRepository;

    public PostComparisonService(
            PostRepository postRepository,
            CommentRepository commentRepository,
            PredictionRepository predictionRepository
    ) {
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
        this.predictionRepository = predictionRepository;
    }

    public PostComparisonResponse compareUserPosts(
            String threadsUserId,
            String sortByRaw,
            String orderRaw,
            Integer minCommentsRaw
    ) {
        SortBy sortBy = SortBy.parse(sortByRaw);
        SortOrder order = SortOrder.parse(orderRaw);
        int minComments = minCommentsRaw == null ? 0 : minCommentsRaw;
        if (minComments < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "minComments phải lớn hơn hoặc bằng 0");
        }

        List<Post> posts = postRepository.findByThreadsUserIdOrderByCreatedAtDesc(threadsUserId);
        if (posts.isEmpty()) {
            return new PostComparisonResponse(
                    0, 0, 0, minComments, CONTROVERSY_SMOOTHING_K,
                    new Highlights(null, null, null, null),
                    List.of()
            );
        }

        List<String> postIds = posts.stream()
                .map(Post::getThreadsPostId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();

        Map<String, AggregatedCounts> predictionSummaries = new HashMap<>();
        Map<String, Long> commentCounts = new HashMap<>();

        if (!postIds.isEmpty()) {
            for (PostPredictionSummary row : predictionRepository.summarizeByPostIds(postIds)) {
                predictionSummaries.put(
                        row.getPostId(),
                        new AggregatedCounts(
                                safeLong(row.getAnalyzedReplies()),
                                safeLong(row.getToxicCount()),
                                safeLong(row.getHateCount()),
                                safeLong(row.getPositiveCount()),
                                safeLong(row.getNegativeCount())
                        )
                );
            }
            for (PostCommentCount row : commentRepository.countGroupedByPostIds(postIds)) {
                commentCounts.put(row.getPostId(), safeLong(row.getTotalReplies()));
            }
        }

        return buildComparison(posts, predictionSummaries, commentCounts, sortBy, order, minComments);
    }

    static PostComparisonResponse buildComparison(
            List<Post> posts,
            Map<String, AggregatedCounts> predictionSummaries,
            Map<String, Long> commentCounts,
            SortBy sortBy,
            SortOrder order,
            int minComments
    ) {
        int totalPosts = posts.size();
        int analyzedPosts = 0;

        Map<String, Instant> sortInstants = new HashMap<>();
        List<PostComparisonItem> items = new ArrayList<>();

        for (Post post : posts) {
            String postId = post.getThreadsPostId();
            AggregatedCounts counts = predictionSummaries.get(postId);
            long analyzed = counts != null ? counts.analyzedReplies() : 0L;
            if (analyzed <= 0) {
                continue;
            }
            analyzedPosts++;

            if (analyzed < minComments) {
                continue;
            }

            long toxic = Math.min(analyzed, Math.max(0L, counts.toxicCount()));
            long hate = Math.min(analyzed, Math.max(0L, counts.hateCount()));
            long positive = Math.min(analyzed, Math.max(0L, counts.positiveCount()));
            long negative = Math.min(analyzed - positive, Math.max(0L, counts.negativeCount()));
            // Nhất quán với StatisticsService: nhãn cảm xúc khác POSITIVE/NEGATIVE tính là trung tính
            long neutral = Math.max(0L, analyzed - positive - negative);

            long totalReplies;
            if (commentCounts.containsKey(postId)) {
                totalReplies = commentCounts.get(postId);
            } else if (post.getTotalReplies() != null && post.getTotalReplies() > 0) {
                totalReplies = post.getTotalReplies();
            } else {
                totalReplies = analyzed;
            }

            double rawControversy = calculateRawControversy(positive, negative, analyzed);
            double controversy = calculateControversyScore(positive, negative, analyzed);

            PostComparisonItem item = new PostComparisonItem(
                    postId,
                    post.getText() != null ? post.getText() : "",
                    post.getPermalink() != null ? post.getPermalink() : "",
                    post.getMediaType() != null ? post.getMediaType() : "TEXT_POST",
                    post.getThreadsTimestamp() != null ? post.getThreadsTimestamp() : "",
                    totalReplies,
                    analyzed,
                    toxic,
                    percent(toxic, analyzed),
                    hate,
                    percent(hate, analyzed),
                    positive,
                    percent(positive, analyzed),
                    neutral,
                    percent(neutral, analyzed),
                    negative,
                    percent(negative, analyzed),
                    calculateNetSentiment(positive, negative, analyzed),
                    rawControversy,
                    controversy,
                    resolveControversyLevel(controversy),
                    analyzed < LOW_SAMPLE_THRESHOLD
            );
            items.add(item);
            sortInstants.put(postId, resolvePostInstant(post));
        }

        Highlights highlights = buildHighlights(items, sortInstants);
        items.sort(buildComparator(sortBy, order, sortInstants));

        return new PostComparisonResponse(
                totalPosts,
                analyzedPosts,
                totalPosts - analyzedPosts,
                minComments,
                CONTROVERSY_SMOOTHING_K,
                highlights,
                List.copyOf(items)
        );
    }

    private static Highlights buildHighlights(
            List<PostComparisonItem> items,
            Map<String, Instant> sortInstants
    ) {
        if (items.isEmpty()) {
            return new Highlights(null, null, null, null);
        }

        PostComparisonItem mostControversial = items.stream()
                .filter(i -> i.controversyScore() > 0.0)
                .min(controversyDescComparator(sortInstants))
                .orElse(null);

        PostComparisonItem mostToxic = items.stream()
                .filter(i -> i.toxicCount() > 0)
                .min(toxicDescComparator(sortInstants))
                .orElse(null);

        PostComparisonItem mostPositive;
        PostComparisonItem mostNegative;
        if (items.size() == 1) {
            PostComparisonItem only = items.get(0);
            mostPositive = only.netSentiment() >= 0.0 ? only : null;
            mostNegative = only.netSentiment() < 0.0 ? only : null;
        } else {
            mostPositive = items.stream()
                    .min(netSentimentDescComparator(sortInstants))
                    .orElse(null);
            mostNegative = items.stream()
                    .min(netSentimentAscComparator(sortInstants))
                    .orElse(null);
        }

        return new Highlights(mostControversial, mostToxic, mostPositive, mostNegative);
    }

    private static Comparator<PostComparisonItem> buildComparator(
            SortBy sortBy,
            SortOrder order,
            Map<String, Instant> sortInstants
    ) {
        boolean desc = order == SortOrder.DESC;
        return switch (sortBy) {
            case CONTROVERSY -> desc
                    ? controversyDescComparator(sortInstants)
                    : Comparator.comparingDouble(PostComparisonItem::controversyScore)
                            .thenComparingLong(PostComparisonItem::analyzedReplies)
                            .thenComparing(PostComparisonItem::postId);
            case TOXIC -> desc
                    ? toxicDescComparator(sortInstants)
                    : Comparator.comparingDouble(PostComparisonItem::toxicPercent)
                            .thenComparingLong(PostComparisonItem::toxicCount)
                            .thenComparing(Comparator.comparingLong(PostComparisonItem::analyzedReplies).reversed())
                            .thenComparing(PostComparisonItem::postId);
            case NET_SENTIMENT -> desc
                    ? netSentimentDescComparator(sortInstants)
                    : netSentimentAscComparator(sortInstants);
            case REPLIES -> desc
                    ? Comparator.comparingLong(PostComparisonItem::analyzedReplies).reversed()
                            .thenComparing(Comparator.comparingDouble(PostComparisonItem::controversyScore).reversed())
                            .thenComparing(PostComparisonItem::postId)
                    : Comparator.comparingLong(PostComparisonItem::analyzedReplies)
                            .thenComparing(PostComparisonItem::postId);
            case NEWEST -> desc
                    ? Comparator.<PostComparisonItem, Instant>comparing(
                                    i -> sortInstants.getOrDefault(i.postId(), Instant.EPOCH))
                            .reversed()
                            .thenComparing(PostComparisonItem::postId)
                    : Comparator.<PostComparisonItem, Instant>comparing(
                                    i -> sortInstants.getOrDefault(i.postId(), Instant.EPOCH))
                            .thenComparing(PostComparisonItem::postId);
        };
    }

    private static Comparator<PostComparisonItem> controversyDescComparator(Map<String, Instant> sortInstants) {
        return Comparator.comparingDouble(PostComparisonItem::controversyScore).reversed()
                .thenComparing(Comparator.comparingLong(PostComparisonItem::analyzedReplies).reversed())
                .thenComparing(Comparator.comparingDouble(PostComparisonItem::toxicPercent).reversed())
                .thenComparing(Comparator.<PostComparisonItem, Instant>comparing(
                        i -> sortInstants.getOrDefault(i.postId(), Instant.EPOCH)).reversed())
                .thenComparing(PostComparisonItem::postId);
    }

    private static Comparator<PostComparisonItem> toxicDescComparator(Map<String, Instant> sortInstants) {
        return Comparator.comparingDouble(PostComparisonItem::toxicPercent).reversed()
                .thenComparing(Comparator.comparingLong(PostComparisonItem::toxicCount).reversed())
                .thenComparing(Comparator.comparingLong(PostComparisonItem::analyzedReplies).reversed())
                .thenComparing(Comparator.<PostComparisonItem, Instant>comparing(
                        i -> sortInstants.getOrDefault(i.postId(), Instant.EPOCH)).reversed())
                .thenComparing(PostComparisonItem::postId);
    }

    private static Comparator<PostComparisonItem> netSentimentDescComparator(Map<String, Instant> sortInstants) {
        return Comparator.comparingDouble(PostComparisonItem::netSentiment).reversed()
                .thenComparing(Comparator.comparingLong(PostComparisonItem::positiveCount).reversed())
                .thenComparing(Comparator.comparingLong(PostComparisonItem::analyzedReplies).reversed())
                .thenComparing(Comparator.<PostComparisonItem, Instant>comparing(
                        i -> sortInstants.getOrDefault(i.postId(), Instant.EPOCH)).reversed())
                .thenComparing(PostComparisonItem::postId);
    }

    private static Comparator<PostComparisonItem> netSentimentAscComparator(Map<String, Instant> sortInstants) {
        return Comparator.comparingDouble(PostComparisonItem::netSentiment)
                .thenComparing(Comparator.comparingLong(PostComparisonItem::negativeCount).reversed())
                .thenComparing(Comparator.comparingLong(PostComparisonItem::analyzedReplies).reversed())
                .thenComparing(Comparator.<PostComparisonItem, Instant>comparing(
                        i -> sortInstants.getOrDefault(i.postId(), Instant.EPOCH)).reversed())
                .thenComparing(PostComparisonItem::postId);
    }

    private static Instant resolvePostInstant(Post post) {
        return StatisticsService.parseTimestamp(post.getThreadsTimestamp())
                .orElseGet(() -> post.getCreatedAt() != null
                        ? post.getCreatedAt().toInstant(ZoneOffset.UTC)
                        : Instant.EPOCH);
    }

    public static double calculateNetSentiment(long positive, long negative, long analyzed) {
        if (analyzed <= 0) return 0.0;
        return round1(((positive - negative) * 100.0) / analyzed);
    }

    public static double calculateRawControversy(long positive, long negative, long analyzed) {
        if (analyzed <= 0) return 0.0;
        return round1((2.0 * Math.min(positive, negative) * 100.0) / analyzed);
    }

    public static double calculateControversyScore(long positive, long negative, long analyzed) {
        if (analyzed <= 0) return 0.0;
        return round1((2.0 * Math.min(positive, negative) * 100.0) / (analyzed + CONTROVERSY_SMOOTHING_K));
    }

    public static ControversyLevel resolveControversyLevel(double controversyScore) {
        if (controversyScore >= CONTROVERSY_HIGH_THRESHOLD) return ControversyLevel.HIGH;
        if (controversyScore >= CONTROVERSY_MEDIUM_THRESHOLD) return ControversyLevel.MEDIUM;
        return ControversyLevel.LOW;
    }

    private static double percent(long part, long total) {
        return total <= 0 ? 0.0 : round1((part * 100.0) / total);
    }

    private static double round1(double value) {
        double rounded = Math.round(value * 10.0) / 10.0;
        return rounded == 0.0 ? 0.0 : rounded;
    }

    private static long safeLong(Long value) {
        return value != null ? value : 0L;
    }
}
