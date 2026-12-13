package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Page Object for Admin Dashboard page (/#/admin/dashboard).
 */
public class AdminDashboardPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By dashboardHeading = By.xpath("//span[contains(normalize-space(), 'Admin Dashboard')]");
    private final By refreshButton = By.cssSelector("button[title='Làm mới dữ liệu']");
    private final By logoutButton = By.cssSelector("button[title='Đăng xuất']");
    private final By usersNavButton = By.xpath("//button[.//div[contains(normalize-space(), 'Quản lý Người dùng')]]");
    private final By subscriptionsNavButton = By.xpath("//button[.//div[contains(normalize-space(), 'Quản lý Gói đăng ký')]]");
    private final By feedbackNavButton = By.xpath("//button[.//div[contains(normalize-space(), 'Phản hồi AI')]]");

    public AdminDashboardPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(dashboardHeading)).isDisplayed();
    }

    public void clickRefresh() {
        wait.until(ExpectedConditions.elementToBeClickable(refreshButton)).click();
    }

    public void clickLogout() {
        wait.until(ExpectedConditions.elementToBeClickable(logoutButton)).click();
    }

    public void goToUsersManagement() {
        wait.until(ExpectedConditions.elementToBeClickable(usersNavButton)).click();
    }

    public void goToSubscriptionsManagement() {
        wait.until(ExpectedConditions.elementToBeClickable(subscriptionsNavButton)).click();
    }

    public void goToFeedbackManagement() {
        wait.until(ExpectedConditions.elementToBeClickable(feedbackNavButton)).click();
    }
}
