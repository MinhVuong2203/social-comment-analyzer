package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;

/**
 * Page Object for User Overview page (/#/overview).
 */
public class OverviewPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By headerUserBadge = By.cssSelector(".header-top-right .user-profile-badge");
    private final By headerUserAvatar = By.cssSelector(".header-top-right .user-avatar-img, .header-top-right .user-avatar-fallback");
    private final By headerUserName = By.cssSelector(".header-top-right .user-badge-name");
    private final By logoutButton = By.cssSelector(".header-top-right .btn-logout");
    private final By toastItems = By.cssSelector(".toast-item");
    private final By summarySection = By.xpath("//*[contains(normalize-space(), 'AI Analysis Summary')]");
    private final By summaryMetricValues = By.cssSelector(".sc-metric-value");
    private final By sentimentSection = By.xpath("//*[contains(normalize-space(), 'Phân loại Sentiment')]");
    private final By toxicitySection = By.xpath("//*[contains(normalize-space(), 'Mức độ Độc hại')]");
    private final By toxicityLevelItems = By.cssSelector(".tc-level-item");
    // Locate by class, not text: the label changes to "Hết lượt phân tích hôm nay" / "Đang phân tích..."
    // when the free quota is used up or a scan is running (see ThreadInfoCard.jsx).
    private final By scanButton = By.cssSelector("button.tic-scan-btn");

    public OverviewPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        WebDriverWait slowWait = new WebDriverWait(driver, Duration.ofSeconds(45));
        return slowWait.until(ExpectedConditions.visibilityOfElementLocated(summarySection)).isDisplayed();
    }

    public boolean isHeaderUserProfileVisible() {
        WebElement badge = wait.until(ExpectedConditions.visibilityOfElementLocated(headerUserBadge));
        WebElement avatar = wait.until(ExpectedConditions.visibilityOfElementLocated(headerUserAvatar));
        WebElement name = wait.until(ExpectedConditions.visibilityOfElementLocated(headerUserName));
        return badge.isDisplayed() && avatar.isDisplayed() && name.isDisplayed() && !name.getText().isBlank();
    }

    public boolean hasSummaryMetrics() {
        return driver.findElements(summaryMetricValues).size() >= 2;
    }

    public boolean isSentimentVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(sentimentSection)).isDisplayed();
    }

    public boolean isToxicityCardVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(toxicitySection)).isDisplayed()
                && driver.findElements(toxicityLevelItems).size() >= 4;
    }

    public boolean isScanButtonVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(scanButton)).isDisplayed();
    }

    /** False when the button is disabled, e.g. the free daily analysis quota is exhausted. */
    public boolean isScanButtonEnabled() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(scanButton)).isEnabled();
    }

    public void clickScanButton() {
        wait.until(ExpectedConditions.elementToBeClickable(scanButton)).click();
    }

    public void waitForToastToDisappear() {
        wait.until(ExpectedConditions.invisibilityOfElementLocated(toastItems));
    }

    public void clickLogout() {
        waitForToastToDisappear();
        wait.until(ExpectedConditions.elementToBeClickable(logoutButton)).click();
    }

    public void navigateToTab(String tabLabel) {
        By tab = By.xpath("//nav//a[contains(normalize-space(), '" + tabLabel + "')] | //header//button[contains(normalize-space(), '" + tabLabel + "')] | //header//a[contains(normalize-space(), '" + tabLabel + "')]");
        wait.until(ExpectedConditions.elementToBeClickable(tab)).click();
    }
}
