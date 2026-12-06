package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.SettingsPage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsUiTest extends BaseUiTest {

    @Test
    @DisplayName("Chuyển hướng về /login khi truy cập /settings mà chưa đăng nhập")
    void shouldRedirectToLoginWhenUnauthenticated() {
        Assumptions.assumeFalse(isAuthenticatedSession(), "Bỏ qua khi đã có phiên đăng nhập");
        openHashRoute("/settings");

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Unauthenticated user should be redirected to /login");
    }

    @Test
    @DisplayName("[Đã đăng nhập] Hiển thị Cài đặt và chuyển đổi Theme Sáng/Tối")
    void shouldSwitchThemeInSettingsWhenAuthenticated() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/settings");

        SettingsPage settingsPage = new SettingsPage(driver, wait);
        assertTrue(settingsPage.isLoaded(), "Settings title should be visible");

        settingsPage.selectLightTheme();
        assertEquals("light", settingsPage.getCurrentDataTheme());

        settingsPage.selectDarkTheme();
        assertEquals("dark", settingsPage.getCurrentDataTheme());
    }
}
