package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.ProfilePage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileVipUiTest extends BaseUiTest {

    @Test
    @DisplayName("Chuyển hướng về /login khi truy cập /profile mà chưa đăng nhập")
    void shouldRedirectToLoginWhenUnauthenticated() {
        Assumptions.assumeFalse(isAuthenticatedSession(), "Bỏ qua khi đã có phiên đăng nhập");
        openHashRoute("/profile");

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Unauthenticated user should be redirected to /login");
    }

    @Test
    @DisplayName("[Đã đăng nhập] Hiển thị trang Cá Nhân & danh sách Gói VIP")
    void shouldDisplayProfileAndVipPlansWhenAuthenticated() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/profile");

        ProfilePage profilePage = new ProfilePage(driver, wait);
        assertTrue(profilePage.isLoaded(), "Profile heading should be visible");
        assertTrue(profilePage.isVipPlansVisible(), "VIP plans section should be visible");
    }
}
