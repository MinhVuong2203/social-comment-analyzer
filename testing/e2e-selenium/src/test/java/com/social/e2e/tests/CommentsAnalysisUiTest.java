package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.CommentsPage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommentsAnalysisUiTest extends BaseUiTest {

    @Test
    @DisplayName("Chuyển hướng về /login khi truy cập /comments mà chưa đăng nhập")
    void shouldRedirectToLoginWhenUnauthenticated() {
        Assumptions.assumeFalse(isAuthenticatedSession(), "Bỏ qua khi đã có phiên đăng nhập");
        openHashRoute("/comments");

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Unauthenticated user should be redirected to /login");
    }

    @Test
    @DisplayName("[Đã đăng nhập] Hiển thị trang Bình luận và kiểm tra ô tìm kiếm")
    void shouldDisplayCommentsPageAndSearchWhenAuthenticated() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/comments");

        CommentsPage commentsPage = new CommentsPage(driver, wait);
        assertTrue(commentsPage.isLoaded(), "Comments page badge should be visible");
        if (commentsPage.hasSearchInput()) {
            commentsPage.searchComment("hello");
            assertEquals("hello", commentsPage.getSearchValue());
        }
    }
}
