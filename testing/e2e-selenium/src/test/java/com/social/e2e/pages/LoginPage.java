package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.ElementClickInterceptedException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Page Object for User Login page (/#/login).
 */
public class LoginPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By threadsLoginButton = By.xpath("//button[contains(normalize-space(), 'Tiếp tục với Threads')]");
    private final By adminLoginLink = By.xpath("//a[contains(normalize-space(), 'Đăng nhập Quản trị viên')]");
    private final By oauthErrorAlert = By.cssSelector("div[role='alert']");
    private final By closeOauthErrorButton = By.cssSelector("div[role='alert'] button[title='Đóng thông báo']");
    private final By heading = By.cssSelector("h1, h2");

    public LoginPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(heading)).isDisplayed();
    }

    public boolean isLoginButtonVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(threadsLoginButton)).isDisplayed();
    }

    public boolean isAdminLoginLinkVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(adminLoginLink)).isDisplayed();
    }

    public void clickThreadsLogin() {
        wait.until(ExpectedConditions.elementToBeClickable(threadsLoginButton)).click();
    }

    public boolean isOAuthErrorAlertVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(oauthErrorAlert)).isDisplayed();
    }

    public String getOAuthErrorText() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(oauthErrorAlert)).getText();
    }

    public void closeOAuthErrorAlert() {
        wait.until(browser -> {
            var button = ExpectedConditions.elementToBeClickable(closeOauthErrorButton).apply(browser);
            if (button == null) {
                return false;
            }
            try {
                button.click();
                return true;
            } catch (ElementClickInterceptedException intercepted) {
                return false;
            }
        });
        wait.until(ExpectedConditions.invisibilityOfElementLocated(oauthErrorAlert));
    }

    public boolean hasOAuthErrorAlert() {
        return !driver.findElements(oauthErrorAlert).isEmpty();
    }

    public String getHeadingText() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(heading)).getText();
    }
}
