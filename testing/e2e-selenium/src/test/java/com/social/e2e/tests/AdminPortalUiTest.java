package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.AdminLoginPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminPortalUiTest extends BaseUiTest {

    @Test
    @DisplayName("Hiển thị form đăng nhập Admin tại /#/admin/login")
    void shouldDisplayAdminLoginForm() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        assertTrue(adminLoginPage.isLoaded(), "Admin login form should be visible");
    }

    @Test
    @DisplayName("Hiển thị cảnh báo khi bỏ trống tên đăng nhập")
    void shouldShowErrorWhenUsernameIsEmpty() {
        openHashRoute("/admin/login");

        AdminLoginPage adminLoginPage = new AdminLoginPage(driver, wait);
        adminLoginPage.login("", "admin123");

        String error = adminLoginPage.getErrorMessage();
        assertFalse(error.isBlank(), "Error message should appear when username is empty");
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
        adminLoginPage.login("admin", "admin123");

        waitForUrlContains("/admin/dashboard");
        assertTrue(driver.getCurrentUrl().contains("/admin/dashboard"),
                "Admin should be redirected to /admin/dashboard after login");
    }
}
