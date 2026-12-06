package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.LoginPage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class UserAuthUiTest extends BaseUiTest {

    @Test
    @DisplayName("Hiển thị trang đăng nhập User và nút đăng nhập")
    void shouldDisplayLoginPage() {
        Assumptions.assumeFalse(isAuthenticatedSession(), "Bỏ qua khi đang chạy trên trình duyệt đã đăng nhập");
        openHashRoute("/login");

        LoginPage loginPage = new LoginPage(driver, wait);
        assertTrue(loginPage.isLoaded(), "Login page heading should be visible");
        assertTrue(loginPage.isLoginButtonVisible(), "Login button should be visible");
    }

    @Test
    @DisplayName("Chuyển hướng về /login khi chưa đăng nhập mà truy cập /overview")
    void shouldRedirectToLoginWhenUnauthenticated() {
        Assumptions.assumeFalse(isAuthenticatedSession(), "Bỏ qua khi đang chạy trên trình duyệt đã đăng nhập");
        openHashRoute("/overview");

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Unauthenticated user should be redirected to /login");
    }
}
