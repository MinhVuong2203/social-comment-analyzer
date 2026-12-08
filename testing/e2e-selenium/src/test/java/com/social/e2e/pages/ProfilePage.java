package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Page Object for User Profile & VIP Subscription page (/#/profile).
 */
public class ProfilePage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By pageHeading = By.xpath("//h2[.//span[contains(normalize-space(), 'Trang Cá Nhân & Gói VIP')]]");
    private final By vipPlansSection = By.xpath("//*[contains(normalize-space(), 'Nâng cấp Gói VIP')]");

    public ProfilePage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(pageHeading)).isDisplayed();
    }

    public boolean isVipPlansVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(vipPlansSection)).isDisplayed();
    }
}
