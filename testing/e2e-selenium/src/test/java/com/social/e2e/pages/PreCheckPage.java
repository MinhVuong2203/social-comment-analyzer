package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.util.List;

/**
 * Page Object for Pre-post Check page (/#/pre-check).
 */
public class PreCheckPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By heroTitle = By.cssSelector("h2.pcp-hero-title");
    private final By draftTextarea = By.cssSelector("textarea.pcp-textarea");
    private final By checkNowButton = By.xpath("//button[contains(@class,'pcp-btn--primary')]");
    private final By clearDraftButton = By.xpath("//button[contains(@class,'pcp-btn') and normalize-space()='Xóa nháp']");
    private final By clearHistoryButton = By.xpath("//button[normalize-space()='Xóa lịch sử']");
    private final By scoreBanner = By.cssSelector(".pcp-score-banner");
    private final By scoreNum = By.cssSelector(".pcp-score-num");
    private final By previewBox = By.cssSelector(".pcp-preview-box");
    private final By taskMiniCards = By.cssSelector(".pcp-task-mini-grid .pcp-task-mini");
    private final By applySuggestionButtons = By.xpath("//div[contains(@class,'pcp-sugg-item')]//button[normalize-space()='Áp dụng']");
    private final By historyItems = By.cssSelector(".pcp-history-list .pcp-history-item");

    public PreCheckPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(heroTitle)).isDisplayed();
    }

    public String getHeroTitleText() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(heroTitle)).getText();
    }

    public void selectTargetType(String label) {
        By btn = By.xpath("//button[contains(@class,'pcp-type-btn') and normalize-space()='" + label + "']");
        WebElement el = wait.until(ExpectedConditions.elementToBeClickable(btn));
        scrollToCenter(el);
        el.click();
    }

    public boolean isTargetTypeActive(String label) {
        By btn = By.xpath("//button[contains(@class,'pcp-type-btn') and normalize-space()='" + label + "']");
        String cls = wait.until(ExpectedConditions.visibilityOfElementLocated(btn)).getAttribute("class");
        return cls != null && cls.contains("pcp-type-btn--active");
    }

    public void enterDraft(String text) {
        WebElement area = wait.until(ExpectedConditions.visibilityOfElementLocated(draftTextarea));
        area.clear();
        if (text != null && !text.isEmpty()) {
            area.sendKeys(text);
        }
    }

    public String getDraftText() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(draftTextarea)).getAttribute("value");
    }

    public boolean isCheckButtonEnabled() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(checkNowButton)).isEnabled();
    }

    public void clickSample(String sampleLabel) {
        By pill = By.xpath("//button[contains(@class,'pcp-sample-pill') and normalize-space()='" + sampleLabel + "']");
        WebElement el = wait.until(ExpectedConditions.elementToBeClickable(pill));
        scrollToCenter(el);
        el.click();
        waitForResult();
    }

    public void waitForResult() {
        wait.until(ExpectedConditions.visibilityOfElementLocated(scoreBanner));
        wait.until(ExpectedConditions.elementToBeClickable(checkNowButton));
    }

    public int getSafetyScore() {
        String raw = wait.until(ExpectedConditions.visibilityOfElementLocated(scoreNum)).getText().trim();
        return Integer.parseInt(raw);
    }

    public String getBannerText() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(scoreBanner)).getText();
    }

    public boolean isPreviewBoxVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(previewBox)).isDisplayed();
    }

    public int getTaskMiniCardCount() {
        return driver.findElements(taskMiniCards).size();
    }

    public boolean hasSuggestions() {
        return !driver.findElements(applySuggestionButtons).isEmpty();
    }

    public void applyFirstSuggestion() {
        List<WebElement> buttons = driver.findElements(applySuggestionButtons);
        if (buttons.isEmpty()) {
            throw new IllegalStateException("No rewrite suggestion button found on PreCheckPage");
        }
        WebElement first = buttons.get(0);
        scrollToCenter(first);
        wait.until(ExpectedConditions.elementToBeClickable(first)).click();
        waitForResult();
    }

    public int getHistoryCount() {
        return driver.findElements(historyItems).size();
    }

    public void clearDraft() {
        List<WebElement> buttons = driver.findElements(clearDraftButton);
        if (!buttons.isEmpty()) {
            scrollToCenter(buttons.get(0));
            wait.until(ExpectedConditions.elementToBeClickable(buttons.get(0))).click();
            wait.until(ExpectedConditions.invisibilityOfElementLocated(scoreBanner));
        }
    }

    public void clearHistory() {
        List<WebElement> buttons = driver.findElements(clearHistoryButton);
        if (!buttons.isEmpty()) {
            scrollToCenter(buttons.get(0));
            wait.until(ExpectedConditions.elementToBeClickable(buttons.get(0))).click();
            wait.until(d -> d.findElements(historyItems).isEmpty());
        }
    }

    private void scrollToCenter(WebElement element) {
        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", element);
    }
}
