package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Page Object for Admin Login page (/#/admin/login).
 */
public class AdminLoginPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By usernameInput = By.id("admin-username");
    private final By passwordInput = By.id("admin-password");
    private final By submitButton = By.cssSelector("button[type='submit']");
    private final By errorBanner = By.xpath("//div[contains(@class, 'text-[#ffb4ab]')]");

    public AdminLoginPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        WebElement userField = wait.until(ExpectedConditions.visibilityOfElementLocated(usernameInput));
        WebElement passField = wait.until(ExpectedConditions.visibilityOfElementLocated(passwordInput));
        return userField.isDisplayed() && passField.isDisplayed();
    }

    public void login(String username, String password) {
        WebElement userField = wait.until(ExpectedConditions.visibilityOfElementLocated(usernameInput));
        userField.clear();
        if (!username.isEmpty()) {
            userField.sendKeys(username);
        }

        WebElement passField = wait.until(ExpectedConditions.visibilityOfElementLocated(passwordInput));
        passField.clear();
        if (!password.isEmpty()) {
            passField.sendKeys(password);
        }

        wait.until(ExpectedConditions.elementToBeClickable(submitButton)).click();
    }

    public String getErrorMessage() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(errorBanner)).getText();
    }
}
