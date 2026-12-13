package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.AdminFeedbackPage;
import com.social.e2e.pages.AdminLoginPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminFeedbackUiTest extends BaseUiTest {

    private AdminFeedbackPage loginAndOpenFeedbackPage() {
        openHashRoute("/admin/login");
        AdminLoginPage loginPage = new AdminLoginPage(driver, wait);
        loginPage.login("admin", "admin123");
        waitForUrlContains("/admin/dashboard");

        openHashRoute("/admin/feedback");
        AdminFeedbackPage feedbackPage = new AdminFeedbackPage(driver, wait);
        assertTrue(feedbackPage.isLoaded(), "Admin AI feedback page heading should be visible");
        feedbackPage.waitForLoadingComplete();
        return feedbackPage;
    }

    @Test
    @DisplayName("Đăng nhập Admin và hiển thị trang Kiểm duyệt Phản hồi AI & Dataset")
    void shouldLoadAdminFeedbackPageAndSummaryAfterLogin() {
        AdminFeedbackPage feedbackPage = loginAndOpenFeedbackPage();

        assertTrue(feedbackPage.areSummaryCardsVisible(), "Summary cards should be visible");
        assertTrue(feedbackPage.areExportButtonsVisible(), "Dataset export buttons should be visible");
        assertFalse(feedbackPage.hasErrorBanner(), "No error banner should be displayed");
    }

    @Test
    @DisplayName("Chuyển tab trạng thái và tìm kiếm trên trang Phản hồi AI")
    void shouldSwitchStatusTabsAndSearchFeedback() {
        AdminFeedbackPage feedbackPage = loginAndOpenFeedbackPage();

        feedbackPage.selectStatusTab("Chờ duyệt");
        assertTrue(feedbackPage.isStatusTabActive("Chờ duyệt"));

        feedbackPage.selectStatusTab("Đã duyệt");
        assertTrue(feedbackPage.isStatusTabActive("Đã duyệt"));

        feedbackPage.selectStatusTab("Từ chối");
        assertTrue(feedbackPage.isStatusTabActive("Từ chối"));

        feedbackPage.selectStatusTab("Tất cả");
        assertTrue(feedbackPage.isStatusTabActive("Tất cả"));

        feedbackPage.search("hello");
        assertEquals("hello", feedbackPage.getSearchValue());
        assertTrue(feedbackPage.hasFeedbackRows() || feedbackPage.isEmptyStateVisible(),
                "Table should render either matching feedback rows or empty state");
        assertFalse(feedbackPage.hasErrorBanner(), "Filtering/searching should not trigger an error");
    }

    @Test
    @DisplayName("Làm mới dữ liệu danh sách Phản hồi AI")
    void shouldRefreshFeedbackList() {
        AdminFeedbackPage feedbackPage = loginAndOpenFeedbackPage();
        feedbackPage.clickRefresh();
        assertTrue(feedbackPage.isLoaded(), "Page should stay loaded after refresh");
        assertFalse(feedbackPage.hasErrorBanner(), "Refresh should not produce an error");
    }

    @Test
    @DisplayName("Mở và đóng modal Chỉnh sửa nhãn & Duyệt khi có dữ liệu")
    void shouldOpenAndCancelEditModalWhenFeedbackExists() {
        AdminFeedbackPage feedbackPage = loginAndOpenFeedbackPage();
        feedbackPage.selectStatusTab("Tất cả");

        if (feedbackPage.hasFeedbackRows()) {
            feedbackPage.openFirstEditModal();
            assertTrue(feedbackPage.isEditModalVisible(), "Edit feedback modal should be visible");

            feedbackPage.closeEditModal();
            assertFalse(feedbackPage.isEditModalVisible(), "Edit feedback modal should close after clicking cancel");
        }
    }

    @Test
    @DisplayName("Quay lại Admin Dashboard từ trang Kiểm duyệt Phản hồi AI")
    void shouldNavigateBackToDashboard() {
        AdminFeedbackPage feedbackPage = loginAndOpenFeedbackPage();
        feedbackPage.goBackToDashboard();
        waitForUrlContains("/admin/dashboard");
        assertTrue(driver.getCurrentUrl().contains("/admin/dashboard"));
    }
}
