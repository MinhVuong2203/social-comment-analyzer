package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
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

    private final By adminPortalBadge = By.xpath("//span[normalize-space()='ADMIN PORTAL']");
    private final By restrictedBadge = By.xpath("//span[normalize-space()='RESTRICTED']");
    private final By usernameInput = By.id("admin-username");
    private final By passwordInput = By.id("admin-password");
    private final By togglePasswordButton = By.cssSelector("button[title='Hiện mật khẩu'], button[title='Ẩn mật khẩu']");
    private final By rememberMeCheckbox = By.xpath("//label[contains(normalize-space(), 'Ghi nhớ phiên')]//input[@type='checkbox']");
    private final By submitButton = By.cssSelector("button[type='submit']");
    private final By loadingSubmitButton = By.xpath("//button[@type='submit' and @disabled and contains(normalize-space(), 'Đang xác thực...')]");
    private final By returnToUserLoginLink = By.xpath("//a[contains(normalize-space(), 'Quay lại đăng nhập người dùng')]");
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

    public boolean areAllUiElementsVisible() {
        return isLoaded()
                && wait.until(ExpectedConditions.visibilityOfElementLocated(adminPortalBadge)).isDisplayed()
                && wait.until(ExpectedConditions.visibilityOfElementLocated(restrictedBadge)).isDisplayed()
                && wait.until(ExpectedConditions.visibilityOfElementLocated(togglePasswordButton)).isDisplayed()
                && wait.until(ExpectedConditions.visibilityOfElementLocated(rememberMeCheckbox)).isDisplayed()
                && wait.until(ExpectedConditions.visibilityOfElementLocated(submitButton)).isDisplayed()
                && wait.until(ExpectedConditions.visibilityOfElementLocated(returnToUserLoginLink)).isDisplayed();
    }

    public void enterPassword(String password) {
        WebElement passField = wait.until(ExpectedConditions.visibilityOfElementLocated(passwordInput));
        passField.clear();
        passField.sendKeys(password);
    }

    public void togglePasswordVisibility() {
        wait.until(ExpectedConditions.elementToBeClickable(togglePasswordButton)).click();
    }

    public String getPasswordInputType() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(passwordInput)).getAttribute("type");
    }

    public void setRememberMe(boolean remember) {
        WebElement checkbox = wait.until(ExpectedConditions.elementToBeClickable(rememberMeCheckbox));
        if (checkbox.isSelected() != remember) {
            checkbox.click();
        }
    }

    public void clickReturnToUserLogin() {
        wait.until(ExpectedConditions.elementToBeClickable(returnToUserLoginLink)).click();
    }

    public boolean hasAdminAuthInLocalStorage() {
        Object result = ((JavascriptExecutor) driver).executeScript("return window.localStorage.getItem('admin_auth') !== null;");
        return Boolean.TRUE.equals(result);
    }

    public boolean hasAdminAuthInSessionStorage() {
        Object result = ((JavascriptExecutor) driver).executeScript("return window.sessionStorage.getItem('admin_auth') !== null;");
        return Boolean.TRUE.equals(result);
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

    public boolean isSubmitDisabledWithLoadingText() {
        WebElement loadingBtn = wait.until(ExpectedConditions.visibilityOfElementLocated(loadingSubmitButton));
        return loadingBtn.isDisplayed() && !loadingBtn.isEnabled();
    }
}
