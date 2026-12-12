package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.AdminDashboardPage;
import com.social.e2e.pages.AdminLoginPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminDashboardUiTest extends BaseUiTest {

    private AdminDashboardPage loginAndOpenDashboard() {
        openHashRoute("/admin/login");
        AdminLoginPage loginPage = new AdminLoginPage(driver, wait);
        loginPage.login("admin", "admin123");
        waitForUrlContains("/admin/dashboard");

        AdminDashboardPage dashboardPage = new AdminDashboardPage(driver, wait);
        assertTrue(dashboardPage.isLoaded(), "Admin dashboard heading should be visible");
        return dashboardPage;
    }

    @Test
    @DisplayName("Đăng nhập Admin và hiển thị trang Admin Dashboard")
    void shouldLoadAdminDashboardAfterLogin() {
        loginAndOpenDashboard();
    }

    @Test
    @DisplayName("Bấm nút Làm mới dữ liệu trên Admin Dashboard")
    void shouldRefreshDashboardData() {
        AdminDashboardPage dashboardPage = loginAndOpenDashboard();
        dashboardPage.clickRefresh();
        assertTrue(dashboardPage.isLoaded(), "Dashboard should remain loaded after refresh");
    }

    @Test
    @DisplayName("Điều hướng từ Dashboard sang Quản lý Người dùng và Gói đăng ký")
    void shouldNavigateToUsersAndSubscriptionsFromDashboard() {
        AdminDashboardPage dashboardPage = loginAndOpenDashboard();
        dashboardPage.goToUsersManagement();
        waitForUrlContains("/admin/users");
        assertTrue(driver.getCurrentUrl().contains("/admin/users"));

        openHashRoute("/admin/dashboard");
        dashboardPage.goToSubscriptionsManagement();
        waitForUrlContains("/admin/subscriptions");
        assertTrue(driver.getCurrentUrl().contains("/admin/subscriptions"));
    }

    @Test
    @DisplayName("Điều hướng từ Dashboard sang Kiểm duyệt Phản hồi AI & Dataset")
    void shouldNavigateToFeedbackManagementFromDashboard() {
        AdminDashboardPage dashboardPage = loginAndOpenDashboard();
        dashboardPage.goToFeedbackManagement();
        waitForUrlContains("/admin/feedback");
        assertTrue(driver.getCurrentUrl().contains("/admin/feedback"));
    }

    @Test
    @DisplayName("Đăng xuất khỏi Admin Dashboard quay về /admin/login")
    void shouldLogoutAndRedirectToAdminLogin() {
        AdminDashboardPage dashboardPage = loginAndOpenDashboard();
        dashboardPage.clickLogout();
        waitForUrlContains("/admin/login");
        assertTrue(driver.getCurrentUrl().contains("/admin/login"));
    }
}
