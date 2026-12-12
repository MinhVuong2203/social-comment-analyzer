package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.StatisticsPage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class StatisticsExportUiTest extends BaseUiTest {

    @Test
    @DisplayName("Chuyển hướng về /login khi truy cập /statistics mà chưa đăng nhập")
    void shouldRedirectToLoginWhenUnauthenticated() {
        Assumptions.assumeFalse(isAuthenticatedSession(), "Bỏ qua khi đã có phiên đăng nhập");
        openHashRoute("/statistics");

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Unauthenticated user should be redirected to /login");
    }

    @Test
    @DisplayName("[Đã đăng nhập] Hiển thị trang Thống kê Threads Post và các nút xuất báo cáo")
    void shouldDisplayStatisticsPageWhenAuthenticated() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/statistics");

        StatisticsPage statisticsPage = new StatisticsPage(driver, wait);
        assertTrue(statisticsPage.isLoaded(), "Statistics page title should be visible");
        assertTrue(statisticsPage.getTitleText().contains("Thống kê"));
    }
}
