package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Page Object for Comments Analysis page (/#/comments).
 */
public class CommentsPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By liveBadge = By.cssSelector(".ct-live-badge");
    private final By searchInput = By.cssSelector("input[type='search'], input[placeholder*='Tìm']");

    public CommentsPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(liveBadge)).isDisplayed();
    }

    public boolean hasSearchInput() {
        return !driver.findElements(searchInput).isEmpty();
    }

    public void searchComment(String keyword) {
        WebElement input = wait.until(ExpectedConditions.visibilityOfElementLocated(searchInput));
        input.clear();
        input.sendKeys(keyword);
    }

    public String getSearchValue() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(searchInput)).getAttribute("value");
    }
}
