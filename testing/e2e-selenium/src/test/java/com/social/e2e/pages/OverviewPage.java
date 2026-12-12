package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Page Object for User Overview page (/#/overview).
 */
public class OverviewPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By summarySection = By.xpath("//*[contains(normalize-space(), 'AI Analysis Summary')]");
    private final By sentimentSection = By.xpath("//*[contains(normalize-space(), 'Phân loại Sentiment')]");
    private final By scanButton = By.xpath("//button[contains(normalize-space(), 'Quét & Phân tích')]");

    public OverviewPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(summarySection)).isDisplayed();
    }

    public boolean isSentimentVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(sentimentSection)).isDisplayed();
    }

    public boolean isScanButtonVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(scanButton)).isDisplayed();
    }

    public void navigateToTab(String tabLabel) {
        By tab = By.xpath("//nav//a[contains(normalize-space(), '" + tabLabel + "')] | //header//button[contains(normalize-space(), '" + tabLabel + "')] | //header//a[contains(normalize-space(), '" + tabLabel + "')]");
        wait.until(ExpectedConditions.elementToBeClickable(tab)).click();
    }
}
