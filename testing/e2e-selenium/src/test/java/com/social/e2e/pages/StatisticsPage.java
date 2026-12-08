package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Page Object for Statistics & Export page (/#/statistics).
 */
public class StatisticsPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By heroTitle = By.cssSelector("h2.st-hero-title");
    private final By exportButtons = By.xpath("//button[contains(normalize-space(), 'CSV') or contains(normalize-space(), 'JSON') or contains(normalize-space(), 'Excel') or contains(normalize-space(), 'Xuất')]");

    public StatisticsPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(heroTitle)).isDisplayed();
    }

    public String getTitleText() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(heroTitle)).getText();
    }

    public int getExportButtonCount() {
        return driver.findElements(exportButtons).size();
    }
}
