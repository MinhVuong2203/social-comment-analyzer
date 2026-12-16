package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.AdminLoginPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.chrome.ChromeDriver;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminPortalUiTest extends BaseUiTest {

    @Test
    @Tag("ci-ui")
    @DisplayName("Hiển thị đầy đủ thành phần form đăng nhập Admin tại /#/admin/login")
    void shouldDisplayAdminLoginForm() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        assertTrue(adminLoginPage.areAllUiElementsVisible(), "All Admin login UI elements should be visible");
    }

    @Test
    @Tag("ci-ui")
    @DisplayName("Hiển thị cảnh báo khi bỏ trống tên đăng nhập")
    void shouldShowErrorWhenUsernameIsEmpty() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        adminLoginPage.login("", "admin123");

        String error = adminLoginPage.getErrorMessage();
        assertFalse(error.isBlank(), "Error message should appear when username is empty");
    }

    @Test
    @Tag("ci-ui")
    @DisplayName("Hiển thị cảnh báo khi bỏ trống cả tên đăng nhập và mật khẩu")
    void shouldShowErrorWhenAllFieldsAreEmpty() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        adminLoginPage.login("", "");

        String error = adminLoginPage.getErrorMessage();
        assertTrue(error.contains("Vui lòng nhập"), "Validation error should appear when all fields are empty");
    }

    @Test
    @Tag("ci-ui")
    @DisplayName("Bật/tắt ẩn hiện mật khẩu bằng nút con mắt trên trang Admin Login")
    void shouldTogglePasswordVisibility() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        adminLoginPage.enterPassword("secret123");
        assertEquals("password", adminLoginPage.getPasswordInputType(), "Password should be masked initially");

        adminLoginPage.togglePasswordVisibility();
        assertEquals("text", adminLoginPage.getPasswordInputType(), "Password should be visible after first toggle");

        adminLoginPage.togglePasswordVisibility();
        assertEquals("password", adminLoginPage.getPasswordInputType(), "Password should be masked again after second toggle");
    }

    @Test
    @DisplayName("Hiển thị thông báo lỗi khi nhập sai mật khẩu Admin")
    void shouldShowErrorWhenCredentialsAreInvalid() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        adminLoginPage.login("admin", "sai_mat_khau_123");

        String error = adminLoginPage.getErrorMessage();
        assertFalse(error.isBlank(), "Error message should appear on invalid credentials");
    }

    @Test
    @DisplayName("Đăng nhập Admin thành công và chuyển sang /admin/dashboard")
    void shouldLoginAsAdminAndNavigateToDashboard() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        adminLoginPage.setRememberMe(false);
        adminLoginPage.login("admin", "admin123");

        waitForUrlContains("/admin/dashboard");
        assertTrue(driver.getCurrentUrl().contains("/admin/dashboard"),
                "Admin should be redirected to /admin/dashboard after login");
        assertTrue(adminLoginPage.hasAdminAuthInSessionStorage(),
                "admin_auth should be saved in sessionStorage when Remember Me is unchecked");
        assertFalse(adminLoginPage.hasAdminAuthInLocalStorage(),
                "admin_auth should not be saved in localStorage when Remember Me is unchecked");
    }

    @Test
    @DisplayName("Lưu phiên Admin vào localStorage khi tích chọn Ghi nhớ phiên")
    void shouldPersistAdminSessionInLocalStorageWhenRememberMeChecked() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        adminLoginPage.setRememberMe(true);
        adminLoginPage.login("admin", "admin123");

        waitForUrlContains("/admin/dashboard");
        assertTrue(adminLoginPage.hasAdminAuthInLocalStorage(),
                "admin_auth should be saved in localStorage when Remember Me is checked");
    }

    @Test
    @Tag("ci-ui")
    @DisplayName("Chuyển về trang đăng nhập User từ liên kết quay lại trên Admin Login")
    void shouldNavigateBackToUserLoginPage() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        adminLoginPage.clickReturnToUserLogin();

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Return link should navigate back to /login");
    }

    @Test
    @DisplayName("Hiển thị trạng thái Đang xác thực và vô hiệu hóa nút submit khi gửi đăng nhập Admin")
    void shouldShowLoadingStateAndDisableSubmitDuringAdminLogin() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        assertTrue(adminLoginPage.isLoaded());

        ChromeDriver chromeDriver = (ChromeDriver) driver;
        chromeDriver.executeCdpCommand("Network.enable", Map.of());
        try {
            chromeDriver.executeCdpCommand("Network.emulateNetworkConditions", Map.of(
                    "offline", false,
                    "latency", 2000,
                    "downloadThroughput", -1,
                    "uploadThroughput", -1
            ));
            adminLoginPage.login("admin", "admin123");
            assertTrue(adminLoginPage.isSubmitDisabledWithLoadingText(),
                    "Submit button should show loading spinner and be disabled while authenticating");
        } finally {
            chromeDriver.executeCdpCommand("Network.emulateNetworkConditions", Map.of(
                    "offline", false,
                    "latency", 0,
                    "downloadThroughput", -1,
                    "uploadThroughput", -1
            ));
            chromeDriver.executeCdpCommand("Network.disable", Map.of());
        }

        waitForUrlContains("/admin/dashboard");
        assertTrue(driver.getCurrentUrl().contains("/admin/dashboard"),
                "Admin should finish redirecting to /admin/dashboard after login");
    }

    @Test
    @DisplayName("Chặn truy cập /#/admin/dashboard và chuyển về /admin/login khi chưa đăng nhập Admin")
    void shouldRedirectToAdminLoginWhenUnauthenticatedAccessingDashboard() {
        openHashRoute("/admin/dashboard");

        waitForUrlContains("/admin/login");
        assertTrue(driver.getCurrentUrl().contains("/admin/login"),
                "Unauthenticated access to /admin/dashboard should redirect to /admin/login");
    }
}
