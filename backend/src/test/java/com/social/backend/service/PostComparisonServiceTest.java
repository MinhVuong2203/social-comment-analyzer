package com.social.backend.service;

import com.social.backend.dto.PostComparisonResponse;
import com.social.backend.dto.PostComparisonResponse.ControversyLevel;
import com.social.backend.dto.PostComparisonResponse.PostComparisonItem;
import com.social.backend.entity.Post;
import com.social.backend.repository.CommentRepository;
import com.social.backend.repository.CommentRepository.PostCommentCount;
import com.social.backend.repository.PostRepository;
import com.social.backend.repository.PredictionRepository;
import com.social.backend.repository.PredictionRepository.PostPredictionSummary;
import com.social.backend.service.PostComparisonService.AggregatedCounts;
import com.social.backend.service.PostComparisonService.SortBy;
import com.social.backend.service.PostComparisonService.SortOrder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Unit Tests - PostComparisonService (So sánh & xếp hạng bài viết)")
class PostComparisonServiceTest {

    @Mock
    private PostRepository postRepository;

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private PredictionRepository predictionRepository;

    @InjectMocks
    private PostComparisonService postComparisonService;

    private static Post post(String id, String text, String timestamp) {
        return Post.builder()
                .threadsPostId(id)
                .threadsUserId("u1")
                .text(text)
                .permalink("https://www.threads.net/@u1/post/" + id)
                .mediaType("TEXT_POST")
                .threadsTimestamp(timestamp)
                .totalReplies(0)
                .analyzed(true)
                .build();
    }

    private static PostPredictionSummary summary(
            String postId,
            Long analyzed,
            Long toxic,
            Long hate,
            Long positive,
            Long negative
    ) {
        return new PostPredictionSummary() {
            @Override public String getPostId() { return postId; }
            @Override public Long getAnalyzedReplies() { return analyzed; }
            @Override public Long getToxicCount() { return toxic; }
            @Override public Long getHateCount() { return hate; }
            @Override public Long getPositiveCount() { return positive; }
            @Override public Long getNegativeCount() { return negative; }
        };
    }

    private static PostCommentCount commentCount(String postId, Long total) {
        return new PostCommentCount() {
            @Override public String getPostId() { return postId; }
            @Override public Long getTotalReplies() { return total; }
        };
    }

    @Test
    @DisplayName("PC-SV-001: User chưa có bài viết nào trả về danh sách rỗng và không gọi query IN rỗng")
    void shouldReturnEmptyWhenUserHasNoPosts() {
        when(postRepository.findByThreadsUserIdOrderByCreatedAtDesc("u1")).thenReturn(List.of());

        PostComparisonResponse res = postComparisonService.compareUserPosts("u1", null, null, null);

        assertEquals(0, res.totalPosts());
        assertEquals(0, res.analyzedPosts());
        assertEquals(0, res.unanalyzedPosts());
        assertTrue(res.items().isEmpty());
        assertNull(res.highlights().mostControversial());
        assertNull(res.highlights().mostToxic());
        assertNull(res.highlights().mostPositive());
        assertNull(res.highlights().mostNegative());
        verify(predictionRepository, never()).summarizeByPostIds(anyCollection());
        verify(commentRepository, never()).countGroupedByPostIds(anyCollection());
    }

    @Test
    @DisplayName("PC-SV-002: Công thức điểm tranh cãi tránh bẫy 100% trung tính, 100% tiêu cực và cỡ mẫu nhỏ")
    void shouldComputeControversyScoreAccuratelyAcrossEdgeCases() {
        // 80 bình luận: 38 pos, 40 neg, 2 neu -> raw = 95.0, smoothed (k=5) = 2*38/85*100 = 89.4
        assertEquals(95.0, PostComparisonService.calculateRawControversy(38, 40, 80));
        assertEquals(89.4, PostComparisonService.calculateControversyScore(38, 40, 80));
        assertEquals(ControversyLevel.HIGH, PostComparisonService.resolveControversyLevel(89.4));

        // 2 bình luận: 1 pos, 1 neg -> raw = 100.0 nhưng smoothed = 2*1/7*100 = 28.6
        assertEquals(100.0, PostComparisonService.calculateRawControversy(1, 1, 2));
        assertEquals(28.6, PostComparisonService.calculateControversyScore(1, 1, 2));
        assertEquals(ControversyLevel.LOW, PostComparisonService.resolveControversyLevel(28.6));

        // 30 bình luận 100% trung tính -> 0
        assertEquals(0.0, PostComparisonService.calculateRawControversy(0, 0, 30));
        assertEquals(0.0, PostComparisonService.calculateControversyScore(0, 0, 30));

        // 40 bình luận 100% tiêu cực (đồng thuận chê) -> 0
        assertEquals(0.0, PostComparisonService.calculateRawControversy(0, 40, 40));
        assertEquals(0.0, PostComparisonService.calculateControversyScore(0, 40, 40));
        assertEquals(-100.0, PostComparisonService.calculateNetSentiment(0, 40, 40));

        // 0 bình luận -> 0, không chia cho 0
        assertEquals(0.0, PostComparisonService.calculateControversyScore(0, 0, 0));
        assertEquals(0.0, PostComparisonService.calculateNetSentiment(0, 0, 0));
    }

    @Test
    @DisplayName("PC-SV-003: Bài tranh cãi cỡ mẫu lớn thắng bài 2 bình luận cho highlight 'gây tranh cãi nhất'")
    void shouldRankHighVolumeControversyAboveTinySample() {
        List<Post> posts = List.of(
                post("tiny", "Bài ít comment", "2026-04-01T10:00:00+0000"),
                post("hot", "Bài tranh cãi lớn", "2026-04-02T10:00:00+0000"),
                post("toxic-consensus", "Bài bị chê đồng loạt", "2026-04-03T10:00:00+0000"),
                post("praised", "Bài được khen hết lời", "2026-04-04T10:00:00+0000"),
                post("unanalyzed", "Bài chưa phân tích", "2026-04-05T10:00:00+0000")
        );

        Map<String, AggregatedCounts> summaries = Map.of(
                "tiny", new AggregatedCounts(2, 0, 0, 1, 1),
                "hot", new AggregatedCounts(80, 16, 4, 38, 40),
                "toxic-consensus", new AggregatedCounts(40, 32, 10, 2, 36),
                "praised", new AggregatedCounts(30, 0, 0, 27, 1)
        );
        Map<String, Long> commentCounts = Map.of(
                "tiny", 2L,
                "hot", 85L,
                "toxic-consensus", 40L,
                "praised", 30L
        );

        PostComparisonResponse res = PostComparisonService.buildComparison(
                posts, summaries, commentCounts, SortBy.CONTROVERSY, SortOrder.DESC, 0
        );

        assertEquals(5, res.totalPosts());
        assertEquals(4, res.analyzedPosts());
        assertEquals(1, res.unanalyzedPosts());
        assertEquals(4, res.items().size());

        // Bài #1 theo điểm tranh cãi phải là "hot", không phải "tiny"
        assertEquals("hot", res.items().get(0).postId());
        assertNotNull(res.highlights().mostControversial());
        assertEquals("hot", res.highlights().mostControversial().postId());
        assertEquals(89.4, res.highlights().mostControversial().controversyScore());
        assertEquals(ControversyLevel.HIGH, res.highlights().mostControversial().controversyLevel());
        assertFalse(res.highlights().mostControversial().lowSample());
        assertEquals(85L, res.highlights().mostControversial().totalReplies());

        // Kiểm tra bài ít mẫu được gắn cờ lowSample
        PostComparisonItem tinyItem = res.items().stream().filter(i -> i.postId().equals("tiny")).findFirst().orElseThrow();
        assertTrue(tinyItem.lowSample());
        assertEquals(28.6, tinyItem.controversyScore());

        // Highlight Toxic nhất, Tích cực nhất, Tiêu cực nhất
        assertEquals("toxic-consensus", res.highlights().mostToxic().postId());
        assertEquals(80.0, res.highlights().mostToxic().toxicPercent());
        assertEquals("praised", res.highlights().mostPositive().postId());
        assertEquals(86.7, res.highlights().mostPositive().netSentiment());
        assertEquals("toxic-consensus", res.highlights().mostNegative().postId());
        assertEquals(-85.0, res.highlights().mostNegative().netSentiment());
    }

    @Test
    @DisplayName("PC-SV-004: Sắp xếp chính xác theo toxic, netSentiment, replies, newest và cả asc/desc")
    void shouldSortByAllSupportedCriteria() {
        List<Post> posts = List.of(
                post("p1", "Bài 1", "2026-04-01T10:00:00+0000"),
                post("p2", "Bài 2", "2026-04-03T10:00:00+0000"),
                post("p3", "Bài 3", "2026-04-02T10:00:00+0000")
        );
        Map<String, AggregatedCounts> summaries = Map.of(
                "p1", new AggregatedCounts(10, 5, 1, 2, 7),   // toxic 50%, net -50, replies 10
                "p2", new AggregatedCounts(30, 3, 0, 24, 3),  // toxic 10%, net +70, replies 30
                "p3", new AggregatedCounts(20, 6, 2, 10, 10)  // toxic 30%, net 0,   replies 20
        );

        PostComparisonResponse byToxicDesc = PostComparisonService.buildComparison(
                posts, summaries, Map.of(), SortBy.TOXIC, SortOrder.DESC, 0);
        assertEquals(List.of("p1", "p3", "p2"), byToxicDesc.items().stream().map(PostComparisonItem::postId).toList());

        PostComparisonResponse byNetAsc = PostComparisonService.buildComparison(
                posts, summaries, Map.of(), SortBy.NET_SENTIMENT, SortOrder.ASC, 0);
        assertEquals(List.of("p1", "p3", "p2"), byNetAsc.items().stream().map(PostComparisonItem::postId).toList());

        PostComparisonResponse byRepliesDesc = PostComparisonService.buildComparison(
                posts, summaries, Map.of(), SortBy.REPLIES, SortOrder.DESC, 0);
        assertEquals(List.of("p2", "p3", "p1"), byRepliesDesc.items().stream().map(PostComparisonItem::postId).toList());

        PostComparisonResponse byNewestDesc = PostComparisonService.buildComparison(
                posts, summaries, Map.of(), SortBy.NEWEST, SortOrder.DESC, 0);
        assertEquals(List.of("p2", "p3", "p1"), byNewestDesc.items().stream().map(PostComparisonItem::postId).toList());
    }

    @Test
    @DisplayName("PC-SV-005: Lọc minComments loại bài ít bình luận nhưng vẫn giữ đúng tổng số bài đã phân tích")
    void shouldFilterByMinComments() {
        List<Post> posts = List.of(
                post("small", "Ít", null),
                post("large", "Nhiều", null)
        );
        Map<String, AggregatedCounts> summaries = Map.of(
                "small", new AggregatedCounts(3, 1, 0, 1, 1),
                "large", new AggregatedCounts(20, 4, 1, 9, 9)
        );

        PostComparisonResponse res = PostComparisonService.buildComparison(
                posts, summaries, Map.of(), SortBy.CONTROVERSY, SortOrder.DESC, 5
        );

        assertEquals(2, res.totalPosts());
        assertEquals(2, res.analyzedPosts());
        assertEquals(5, res.minCommentsApplied());
        assertEquals(1, res.items().size());
        assertEquals("large", res.items().get(0).postId());
    }

    @Test
    @DisplayName("PC-SV-006: Không có bài tranh cãi hoặc không có toxic thì highlight tương ứng trả về null")
    void shouldReturnNullHighlightsWhenNoControversyOrNoToxicity() {
        List<Post> posts = List.of(post("clean", "Toàn khen", null));
        Map<String, AggregatedCounts> summaries = Map.of(
                "clean", new AggregatedCounts(10, 0, 0, 8, 0)
        );

        PostComparisonResponse res = PostComparisonService.buildComparison(
                posts, summaries, Map.of(), SortBy.CONTROVERSY, SortOrder.DESC, 0
        );

        assertNull(res.highlights().mostControversial());
        assertNull(res.highlights().mostToxic());
        assertNotNull(res.highlights().mostPositive());
        assertEquals("clean", res.highlights().mostPositive().postId());
        assertNull(res.highlights().mostNegative());
    }

    @Test
    @DisplayName("PC-SV-007: Tham số sortBy, order hoặc minComments không hợp lệ trả 400")
    void shouldRejectInvalidQueryParameters() {
        ResponseStatusException badSort = assertThrows(ResponseStatusException.class,
                () -> postComparisonService.compareUserPosts("u1", "unknown", "desc", 0));
        assertEquals(HttpStatus.BAD_REQUEST, badSort.getStatusCode());

        ResponseStatusException badOrder = assertThrows(ResponseStatusException.class,
                () -> postComparisonService.compareUserPosts("u1", "controversy", "up", 0));
        assertEquals(HttpStatus.BAD_REQUEST, badOrder.getStatusCode());

        ResponseStatusException badMin = assertThrows(ResponseStatusException.class,
                () -> postComparisonService.compareUserPosts("u1", "controversy", "desc", -1));
        assertEquals(HttpStatus.BAD_REQUEST, badMin.getStatusCode());
    }

    @Test
    @DisplayName("PC-SV-008: Đọc tổng hợp từ PredictionRepository & CommentRepository trong 1 lần gọi, xử lý an toàn trường null")
    void shouldAggregateFromRepositoriesSafely() {
        Post p1 = post("p1", "Bài test", "2026-04-05T10:00:00+0000");
        when(postRepository.findByThreadsUserIdOrderByCreatedAtDesc("u1")).thenReturn(List.of(p1));
        when(predictionRepository.summarizeByPostIds(List.of("p1")))
                .thenReturn(List.of(summary("p1", 10L, null, 0L, 5L, 5L)));
        when(commentRepository.countGroupedByPostIds(List.of("p1")))
                .thenReturn(List.of(commentCount("p1", 12L)));

        PostComparisonResponse res = postComparisonService.compareUserPosts("u1", "controversy", "desc", 0);

        assertEquals(1, res.items().size());
        PostComparisonItem item = res.items().get(0);
        assertEquals(12L, item.totalReplies());
        assertEquals(10L, item.analyzedReplies());
        assertEquals(0L, item.toxicCount());
        assertEquals(0.0, item.netSentiment());
        assertEquals(66.7, item.controversyScore());
        assertEquals(ControversyLevel.HIGH, item.controversyLevel());
    }
}
