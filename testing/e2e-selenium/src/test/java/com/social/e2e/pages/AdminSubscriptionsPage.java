package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Page Object for Admin Subscriptions & VIP Plans page (/#/admin/subscriptions).
 */
public class AdminSubscriptionsPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By pageHeading = By.xpath("//span[contains(normalize-space(), 'Quản lý Gói VIP')]");
    private final By plansTab = By.xpath("//button[.//span[contains(normalize-space(), 'Danh mục Gói VIP')]]");
    private final By subscriptionsTab = By.xpath("//button[.//span[contains(normalize-space(), 'Đăng ký VIP')]]");
    private final By paymentsTab = By.xpath("//button[.//span[contains(normalize-space(), 'Giao dịch')]]");
    private final By backButton = By.cssSelector("button[title='Quay lại Dashboard']");

    public AdminSubscriptionsPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(pageHeading)).isDisplayed();
    }

    public void openPlansTab() {
        wait.until(ExpectedConditions.elementToBeClickable(plansTab)).click();
    }

    public void openSubscriptionsTab() {
        wait.until(ExpectedConditions.elementToBeClickable(subscriptionsTab)).click();
    }

    public void openPaymentsTab() {
        wait.until(ExpectedConditions.elementToBeClickable(paymentsTab)).click();
    }

    public boolean isTabActive(String tabTitlePrefix) {
        By activeTab = By.xpath("//button[contains(@class, 'bg-[#1a1a2e]') and .//span[contains(normalize-space(), '" + tabTitlePrefix + "')]]");
        return wait.until(ExpectedConditions.visibilityOfElementLocated(activeTab)).isDisplayed();
    }

    public void goBackToDashboard() {
        wait.until(ExpectedConditions.elementToBeClickable(backButton)).click();
    }
}
