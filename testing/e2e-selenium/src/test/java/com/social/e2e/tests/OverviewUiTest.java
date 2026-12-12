package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.OverviewPage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class OverviewUiTest extends BaseUiTest {

    @Test
    @DisplayName("Chuyển hướng về /login khi truy cập /overview mà chưa đăng nhập")
    void shouldRedirectToLoginWhenUnauthenticated() {
        Assumptions.assumeFalse(isAuthenticatedSession(), "Bỏ qua khi đã có phiên đăng nhập");
        openHashRoute("/overview");

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Unauthenticated user should be redirected to /login");
    }

    @Test
    @DisplayName("[Đã đăng nhập] Hiển thị Overview: Summary, Sentiment và nút Quét & Phân tích")
    void shouldDisplayOverviewCardsWhenAuthenticated() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/overview");

        OverviewPage overviewPage = new OverviewPage(driver, wait);
        assertTrue(overviewPage.isLoaded(), "AI Analysis Summary card should be visible");
        assertTrue(overviewPage.isSentimentVisible(), "Sentiment card should be visible");
        assertTrue(overviewPage.isScanButtonVisible(), "Scan & Analyze button should be visible");
    }
}
