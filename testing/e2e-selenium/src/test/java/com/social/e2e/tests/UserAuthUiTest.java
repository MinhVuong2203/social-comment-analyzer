package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.LoginPage;
import com.social.e2e.pages.OverviewPage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserAuthUiTest extends BaseUiTest {

    @Test
    @Tag("ci-ui")
    @DisplayName("Hiển thị trang đăng nhập User, nút Threads và link Admin")
    void shouldDisplayLoginPage() {
        openHashRoute("/login");

        LoginPage loginPage = new LoginPage(driver, wait);
        assertTrue(loginPage.isLoaded(), "Login page heading should be visible");
        assertTrue(loginPage.isLoginButtonVisible(), "Threads login button should be visible");
        assertTrue(loginPage.isAdminLoginLinkVisible(), "Admin login link should be visible");
    }

    @Test
    @DisplayName("Click nút Tiếp tục với Threads chuyển hướng sang trang OAuth Meta/Threads")
    void shouldRedirectToThreadsOAuthWhenClickingLoginButton() {
        openHashRoute("/login");

        LoginPage loginPage = new LoginPage(driver, wait);
        loginPage.clickThreadsLogin();

        By ngrokVisitButton = By.xpath("//*[self::button or self::a][contains(normalize-space(), 'Visit Site')]");
        wait.until(ExpectedConditions.or(
                ExpectedConditions.urlContains("threads."),
                ExpectedConditions.urlContains("oauth"),
                ExpectedConditions.urlContains("instagram.com"),
                ExpectedConditions.elementToBeClickable(ngrokVisitButton)
        ));
        if (driver.getCurrentUrl().contains("ngrok")) {
            List<WebElement> visitButtons = driver.findElements(ngrokVisitButton);
            if (!visitButtons.isEmpty()) {
                wait.until(ExpectedConditions.elementToBeClickable(visitButtons.get(0))).click();
            }
        }

        wait.until(ExpectedConditions.or(
                ExpectedConditions.urlContains("threads."),
                ExpectedConditions.urlContains("oauth"),
                ExpectedConditions.urlContains("instagram.com")
        ));
        String currentUrl = driver.getCurrentUrl();
        assertTrue(currentUrl.contains("threads.") || currentUrl.contains("oauth") || currentUrl.contains("instagram.com"),
                "Clicking Threads login should redirect to Threads/Meta OAuth URL, got: " + currentUrl);
    }

    @Test
    @Tag("ci-ui")
    @DisplayName("Chuyển hướng về /login khi chưa đăng nhập mà truy cập /overview, /analyze hoặc /dashboard")
    void shouldRedirectToLoginWhenUnauthenticated() {
        for (String route : new String[]{"/overview", "/analyze", "/dashboard"}) {
            openHashRoute(route);
            waitForUrlContains("/login");
            assertTrue(driver.getCurrentUrl().contains("/login"),
                    "Unauthenticated user accessing " + route + " should be redirected to /login");
        }
    }

    @Test
    @Tag("ci-ui")
    @DisplayName("Hiển thị thông báo lỗi thân thiện khi OAuth Threads trả về ?error=access_denied")
    void shouldDisplayErrorWhenOAuthAccessDenied() {
        openHashRoute("/login?error=access_denied");

        LoginPage loginPage = new LoginPage(driver, wait);
        assertTrue(loginPage.isOAuthErrorAlertVisible(), "OAuth access_denied error banner should be visible");
        assertTrue(loginPage.getOAuthErrorText().contains("hủy cấp quyền"),
                "Error text should mention cancelled authorization");

        loginPage.closeOAuthErrorAlert();
        assertFalse(loginPage.hasOAuthErrorAlert(), "Error alert should disappear after clicking close");
    }

    @Test
    @Tag("user-auth")
    @Tag("mutating")
    @DisplayName("[Session riêng] Đăng xuất người dùng từ Header quay về /login")
    void shouldLogoutAndRedirectToLogin() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DsessionCookie hoặc -DdebuggerAddress để chạy test đăng xuất");
        openHashRoute("/overview");

        OverviewPage overviewPage = new OverviewPage(driver, wait);
        assertTrue(overviewPage.isLoaded(), "Overview page should load before logout");
        overviewPage.clickLogout();

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "User should be redirected to /login after logout");
    }
}
