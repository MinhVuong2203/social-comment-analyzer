package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Page Object for User Settings page (/#/settings).
 */
public class SettingsPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By pageTitle = By.cssSelector("h2.settings-title");
    private final By darkThemeButton = By.xpath("//button[.//span[normalize-space()='Tối']]");
    private final By lightThemeButton = By.xpath("//button[.//span[normalize-space()='Sáng']]");

    public SettingsPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(pageTitle)).isDisplayed();
    }

    public void selectLightTheme() {
        WebElement btn = wait.until(ExpectedConditions.elementToBeClickable(lightThemeButton));
        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", btn);
        btn.click();
    }

    public void selectDarkTheme() {
        WebElement btn = wait.until(ExpectedConditions.elementToBeClickable(darkThemeButton));
        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", btn);
        btn.click();
    }

    public String getCurrentDataTheme() {
        return driver.findElement(By.tagName("html")).getAttribute("data-theme");
    }
}
