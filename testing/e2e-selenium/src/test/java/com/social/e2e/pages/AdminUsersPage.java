package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Page Object for Admin Users Management page (/#/admin/users).
 */
public class AdminUsersPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By pageHeading = By.xpath("//span[contains(normalize-space(), 'Quản lý Người dùng')]");
    private final By searchInput = By.cssSelector("input[placeholder*='Tìm theo tên']");
    private final By statusSelect = By.xpath("//select[option[@value='BLOCKED']]");
    private final By vipSelect = By.xpath("//select[option[@value='VIP']]");
    private final By backButton = By.cssSelector("button[title='Quay lại Dashboard']");

    public AdminUsersPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(pageHeading)).isDisplayed();
    }

    public void search(String keyword) {
        WebElement input = wait.until(ExpectedConditions.visibilityOfElementLocated(searchInput));
        input.clear();
        input.sendKeys(keyword);
    }

    public String getSearchValue() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(searchInput)).getAttribute("value");
    }

    public void selectStatus(String value) {
        WebElement selectEl = wait.until(ExpectedConditions.visibilityOfElementLocated(statusSelect));
        new Select(selectEl).selectByValue(value);
    }

    public void selectVipFilter(String value) {
        WebElement selectEl = wait.until(ExpectedConditions.visibilityOfElementLocated(vipSelect));
        new Select(selectEl).selectByValue(value);
    }

    public void goBackToDashboard() {
        wait.until(ExpectedConditions.elementToBeClickable(backButton)).click();
    }
}
