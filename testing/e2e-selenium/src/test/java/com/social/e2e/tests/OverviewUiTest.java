package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.OverviewPage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class OverviewUiTest extends BaseUiTest {

    @Test
    @DisplayName("Chuyển hướng về /login khi truy cập /overview mà chưa đăng nhập")
    void shouldRedirectToLoginWhenUnauthenticated() {
        openHashRoute("/overview");

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Unauthenticated user should be redirected to /login");
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Hiển thị Overview: Summary, Toxicity, Sentiment và nút Quét & Phân tích")
    void shouldDisplayOverviewCardsWhenAuthenticated() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/overview");

        OverviewPage overviewPage = new OverviewPage(driver, wait);
        assertTrue(overviewPage.isLoaded(), "AI Analysis Summary card should be visible");
        assertTrue(overviewPage.hasSummaryMetrics(), "Summary metrics (Replies & PhoBERT confidence) should render");
        assertTrue(overviewPage.isSentimentVisible(), "Sentiment card should be visible");
        assertTrue(overviewPage.isToxicityCardVisible(), "Toxicity card with 4 risk levels should be visible");
        assertTrue(overviewPage.isScanButtonVisible(), "Scan & Analyze button should be visible");
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Hiển thị Avatar và Username trên thanh Header")
    void shouldDisplayUserProfileBadgeInHeaderWhenAuthenticated() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/overview");

        OverviewPage overviewPage = new OverviewPage(driver, wait);
        assertTrue(overviewPage.isHeaderUserProfileVisible(),
                "Header should show user avatar/fallback and username badge");
    }

    @Test
    @Tag("user-auth")
    @Tag("mutating")
    @DisplayName("[Local/Test DB] Bấm Quét & Phân tích trên Overview và hiển thị kết quả")
    void shouldTriggerScanAnalysisWhenMutatingEnabled() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/overview");

        OverviewPage overviewPage = new OverviewPage(driver, wait);
        assertTrue(overviewPage.isScanButtonVisible(), "Scan & Analyze button should be visible");
        Assumptions.assumeTrue(overviewPage.isScanButtonEnabled(),
                "Tài khoản đã hết lượt phân tích hôm nay (Free: 3 lượt/ngày) - dùng tài khoản VIP/ADMIN hoặc chờ reset quota");
        overviewPage.clickScanButton();
        overviewPage.waitForToastToDisappear();
        assertTrue(overviewPage.isLoaded(), "Overview summary should remain visible after analysis");
    }
}
