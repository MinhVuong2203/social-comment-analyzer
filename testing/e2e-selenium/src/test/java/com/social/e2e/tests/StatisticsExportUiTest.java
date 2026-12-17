package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.StatisticsPage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatisticsExportUiTest extends BaseUiTest {

    @Test
    @DisplayName("Chuyển hướng về /login khi truy cập /statistics mà chưa đăng nhập")
    void shouldRedirectToLoginWhenUnauthenticated() {
        openHashRoute("/statistics");

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Unauthenticated user should be redirected to /login");
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Hiển thị trang Thống kê Threads Post và các nút xuất báo cáo")
    void shouldDisplayStatisticsPageWhenAuthenticated() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/statistics");

        StatisticsPage statisticsPage = new StatisticsPage(driver, wait);
        assertTrue(statisticsPage.isLoaded(), "Statistics page title should be visible");
        statisticsPage.switchSubTab("Chi tiết 1 bài");
        assertTrue(statisticsPage.getTitleText().contains("Thống kê"));
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Chuyển sang tab So sánh bài viết, kiểm tra độ phủ phân tích và bật/tắt Công thức")
    void shouldSwitchToCompareTabToggleFormulaAndShowCoverage() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/statistics");

        StatisticsPage statisticsPage = new StatisticsPage(driver, wait);
        assertTrue(statisticsPage.isLoaded());

        statisticsPage.switchSubTab("So sánh bài viết");
        assertTrue(statisticsPage.isSubTabSelected("So sánh bài viết"));
        assertTrue(statisticsPage.getTitleText().contains("So sánh giữa các bài viết"));

        statisticsPage.waitForComparisonLoaded();
        assertTrue(statisticsPage.getCoverageText().contains("bài đã phân tích"),
                "Should show analyzed post coverage summary");

        assertFalse(statisticsPage.isFormulaBoxVisible(), "Formula box should be collapsed initially");
        statisticsPage.toggleFormula();
        assertTrue(statisticsPage.isFormulaBoxVisible(), "Formula box should expand after clicking Công thức");
        statisticsPage.toggleFormula();
        assertFalse(statisticsPage.isFormulaBoxVisible(), "Formula box should collapse after second click");
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Sắp xếp, tìm kiếm và lọc danh sách trong tab So sánh bài viết")
    void shouldSortSearchAndFilterInPostComparisonTab() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/statistics");

        StatisticsPage statisticsPage = new StatisticsPage(driver, wait);
        assertTrue(statisticsPage.isLoaded());
        statisticsPage.switchSubTab("So sánh bài viết");
        statisticsPage.waitForComparisonLoaded();

        if (statisticsPage.hasComparisonData()) {
            statisticsPage.selectSortPill("Toxic cao nhất");
            assertTrue(statisticsPage.isSortPillActive("Toxic cao nhất"));
            statisticsPage.selectSortPill("Net cao nhất");
            assertTrue(statisticsPage.isSortPillActive("Net cao nhất"));

            statisticsPage.searchComparison("__e2e_no_match__");
            assertEquals("__e2e_no_match__", statisticsPage.getComparisonSearchValue());
            assertEquals(0, statisticsPage.getComparisonRowCount());
            assertTrue(statisticsPage.isComparisonEmptyFilterMessageVisible());

            statisticsPage.searchComparison("");
            assertTrue(statisticsPage.getComparisonRowCount() >= 1);

            boolean initialFilter = statisticsPage.isHideUnderFiveRepliesChecked();
            statisticsPage.toggleHideUnderFiveReplies();
            assertEquals(!initialFilter, statisticsPage.isHideUnderFiveRepliesChecked());
            statisticsPage.toggleHideUnderFiveReplies();
            assertEquals(initialFilter, statisticsPage.isHideUnderFiveRepliesChecked());
        }
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Chuyển sang tab Bản đồ nhiệt, đổi khoảng thời gian và chỉ số màu")
    void shouldSwitchToHeatmapTabAndChangeFiltersAndMetrics() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/statistics");

        StatisticsPage statisticsPage = new StatisticsPage(driver, wait);
        assertTrue(statisticsPage.isLoaded());

        statisticsPage.switchSubTab("Bản đồ nhiệt");
        assertTrue(statisticsPage.isSubTabSelected("Bản đồ nhiệt"));
        assertTrue(statisticsPage.getTitleText().contains("Bản đồ nhiệt"));

        statisticsPage.waitForHeatmapLoaded();
        assertTrue(statisticsPage.getTimezoneLabelText().contains("Múi giờ"));

        statisticsPage.selectDayRange("7 ngày");
        assertTrue(statisticsPage.isDayRangeActive("7 ngày"));
        statisticsPage.selectDayRange("Tất cả");
        assertTrue(statisticsPage.isDayRangeActive("Tất cả"));

        if (statisticsPage.hasHeatmapData()) {
            statisticsPage.selectMetric("Tỉ lệ Toxic (%)");
            assertTrue(statisticsPage.isMetricActive("Tỉ lệ Toxic (%)"));
            statisticsPage.selectMetric("Tiêu cực");
            assertTrue(statisticsPage.isMetricActive("Tiêu cực"));
            statisticsPage.selectMetric("Số lượng Toxic");
            assertTrue(statisticsPage.isMetricActive("Số lượng Toxic"));
        }
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Chuyển độ chia 24 giờ/Khung 3h và ghim/bỏ ghim ô trên Bản đồ nhiệt")
    void shouldToggleGranularityAndPinHeatmapCell() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/statistics");

        StatisticsPage statisticsPage = new StatisticsPage(driver, wait);
        assertTrue(statisticsPage.isLoaded());
        statisticsPage.switchSubTab("Bản đồ nhiệt");
        statisticsPage.waitForHeatmapLoaded();

        if (statisticsPage.hasHeatmapData()) {
            statisticsPage.selectGranularity("Khung 3h");
            assertEquals(8, statisticsPage.getHeatmapColumnHeaderCount(), "3h granularity should have 8 columns");
            assertEquals(7 * 8, statisticsPage.getHeatmapCellCount(), "3h matrix should render 7x8 cells");

            statisticsPage.selectGranularity("24 giờ");
            assertEquals(24, statisticsPage.getHeatmapColumnHeaderCount(), "1h granularity should have 24 columns");
            assertEquals(7 * 24, statisticsPage.getHeatmapCellCount(), "1h matrix should render 7x24 cells");

            statisticsPage.pinFirstCell();
            assertTrue(statisticsPage.isInspectorVisible(), "Cell inspector should remain visible");
            assertTrue(statisticsPage.isPinnedBadgeVisible(), "Pinned badge should appear when cell is clicked");

            statisticsPage.unpinCell();
            assertFalse(statisticsPage.isPinnedBadgeVisible(), "Pinned badge should disappear after unpinning");
        }
    }
}
