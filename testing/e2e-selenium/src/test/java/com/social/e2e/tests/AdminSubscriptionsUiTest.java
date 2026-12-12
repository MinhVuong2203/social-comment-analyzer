package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.AdminLoginPage;
import com.social.e2e.pages.AdminSubscriptionsPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminSubscriptionsUiTest extends BaseUiTest {

    private AdminSubscriptionsPage loginAndOpenSubscriptionsPage() {
        openHashRoute("/admin/login");
        AdminLoginPage loginPage = new AdminLoginPage(driver, wait);
        loginPage.login("admin", "admin123");
        waitForUrlContains("/admin/dashboard");

        openHashRoute("/admin/subscriptions");
        AdminSubscriptionsPage subscriptionsPage = new AdminSubscriptionsPage(driver, wait);
        assertTrue(subscriptionsPage.isLoaded(), "Admin subscriptions page heading should be visible");
        return subscriptionsPage;
    }

    @Test
    @DisplayName("Đăng nhập Admin và hiển thị trang Quản lý Gói VIP")
    void shouldLoadAdminSubscriptionsPageAfterLogin() {
        loginAndOpenSubscriptionsPage();
    }

    @Test
    @DisplayName("Chuyển đổi giữa 3 tab: Danh mục Gói VIP, Đăng ký VIP, Giao dịch")
    void shouldSwitchBetweenSubscriptionTabs() {
        AdminSubscriptionsPage subscriptionsPage = loginAndOpenSubscriptionsPage();

        subscriptionsPage.openSubscriptionsTab();
        assertTrue(subscriptionsPage.isTabActive("Đăng ký VIP"));

        subscriptionsPage.openPaymentsTab();
        assertTrue(subscriptionsPage.isTabActive("Giao dịch"));

        subscriptionsPage.openPlansTab();
        assertTrue(subscriptionsPage.isTabActive("Danh mục Gói VIP"));
    }

    @Test
    @DisplayName("Quay lại Admin Dashboard từ trang Quản lý Gói VIP")
    void shouldNavigateBackToDashboard() {
        AdminSubscriptionsPage subscriptionsPage = loginAndOpenSubscriptionsPage();
        subscriptionsPage.goBackToDashboard();
        waitForUrlContains("/admin/dashboard");
        assertTrue(driver.getCurrentUrl().contains("/admin/dashboard"));
    }
}
