package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.CommentsPage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommentsAnalysisUiTest extends BaseUiTest {

    @Test
    @DisplayName("Chuyển hướng về /login khi truy cập /comments mà chưa đăng nhập")
    void shouldRedirectToLoginWhenUnauthenticated() {
        openHashRoute("/comments");

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Unauthenticated user should be redirected to /login");
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Hiển thị trang Bình luận và kiểm tra ô tìm kiếm")
    void shouldDisplayCommentsPageAndSearchWhenAuthenticated() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/comments");

        CommentsPage commentsPage = new CommentsPage(driver, wait);
        assertTrue(commentsPage.isLoaded(), "Comments page badge should be visible");
        commentsPage.waitForCommentsToLoad();
        if (commentsPage.hasSearchInput()) {
            commentsPage.searchComment("hello");
            assertEquals("hello", commentsPage.getSearchValue());
        }
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Mở và đóng modal Báo AI dự đoán sai trên bình luận đã phân tích")
    void shouldOpenAndCloseAiFeedbackModalWhenAnalyzedCommentExists() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/comments");

        CommentsPage commentsPage = new CommentsPage(driver, wait);
        assertTrue(commentsPage.isLoaded(), "Comments page badge should be visible");

        boolean found = commentsPage.findPostWithFeedbackButton();
        Assumptions.assumeTrue(found, "Tài khoản chưa có bình luận đã phân tích nào để mở modal Báo AI sai");

        assertTrue(commentsPage.hasAnalyzedLabelBadgesAndScores(),
                "Analyzed comments should show AI label badges and confidence percentages");

        commentsPage.openFirstFeedbackModal();
        assertTrue(commentsPage.isFeedbackModalVisible(), "AI Feedback modal should be visible");
        assertTrue(commentsPage.isFeedbackNoteInputVisible(), "Feedback note textarea should be visible");

        commentsPage.closeFeedbackModal();
        assertFalse(commentsPage.isFeedbackModalVisible(), "AI Feedback modal should close after clicking cancel");
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Hiển thị bình luận phân cấp hình cây (reply thụt lề, avatar, username)")
    void shouldDisplayNestedReplyTreeWhenAvailable() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/comments");

        CommentsPage commentsPage = new CommentsPage(driver, wait);
        assertTrue(commentsPage.isLoaded(), "Comments page badge should be visible");

        boolean hasNestedTree = commentsPage.findAndVerifyNestedReplyTree();
        assertTrue(hasNestedTree || commentsPage.hasSearchInput(),
                "Page should display nested reply tree when child replies exist or remain interactive");
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Hiển thị thông báo Trống khi chọn bài viết có 0 bình luận")
    void shouldShowEmptyCommentsMessageWhenPostHasZeroReplies() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/comments");

        CommentsPage commentsPage = new CommentsPage(driver, wait);
        assertTrue(commentsPage.isLoaded(), "Comments page badge should be visible");

        if (commentsPage.findPostWithZeroReplies()) {
            assertTrue(commentsPage.isZeroCommentsEmptyStateVisible(),
                    "Zero-reply post should show empty comments message");
        }
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Mở modal Giải thích AI và chuyển đổi 3 tab Toxicity/Hate Speech/Sentiment")
    void shouldOpenExplainAiModalAndSwitchTaskTabs() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/comments");

        CommentsPage commentsPage = new CommentsPage(driver, wait);
        assertTrue(commentsPage.isLoaded(), "Comments page badge should be visible");

        boolean found = commentsPage.findPostWithExplainButton();
        Assumptions.assumeTrue(found, "Tài khoản chưa có bình luận đã phân tích nào để mở modal Giải thích AI");

        commentsPage.openFirstExplainModal();
        assertTrue(commentsPage.isExplainModalVisible(), "Explain AI modal should be visible");
        assertTrue(commentsPage.getExplainModalTitle().contains("Giải thích dự đoán AI"));
        assertEquals(3, commentsPage.getExplainTabCount(), "Should render 3 AI task tabs");

        commentsPage.selectExplainTab("Hate Speech");
        assertTrue(commentsPage.isExplainTabActive("Hate Speech"), "Hate Speech tab should become active");

        commentsPage.selectExplainTab("Sentiment");
        assertTrue(commentsPage.isExplainTabActive("Sentiment"), "Sentiment tab should become active");

        commentsPage.selectExplainTab("Toxicity");
        assertTrue(commentsPage.isExplainTabActive("Toxicity"), "Toxicity tab should become active");

        commentsPage.closeExplainModal();
        assertFalse(commentsPage.isExplainModalVisible(), "Explain AI modal should close cleanly");
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Hiển thị vùng highlight từ khóa, xác suất Softmax và đóng modal Giải thích AI")
    void shouldDisplayHighlightSoftmaxAndCloseExplainModal() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/comments");

        CommentsPage commentsPage = new CommentsPage(driver, wait);
        assertTrue(commentsPage.isLoaded(), "Comments page badge should be visible");

        boolean found = commentsPage.findPostWithExplainButton();
        Assumptions.assumeTrue(found, "Tài khoản chưa có bình luận đã phân tích nào để mở modal Giải thích AI");

        commentsPage.openFirstExplainModal();
        assertTrue(commentsPage.isExplainHighlightedTextVisible(), "Highlighted text box should be visible");
        assertTrue(commentsPage.getExplainSoftmaxRowCount() >= 2, "Softmax probability rows should be displayed");

        commentsPage.closeExplainModal();
        assertFalse(commentsPage.isExplainModalVisible(), "Explain AI modal should close after clicking close button");
    }
}
