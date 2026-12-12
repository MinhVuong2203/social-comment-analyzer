package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Page Object for Comments Analysis page (/#/comments).
 */
public class CommentsPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By liveBadge = By.cssSelector(".ct-live-badge");
    private final By postSelect = By.cssSelector("select.ct-post-select");
    private final By refreshButtonLoading = By.cssSelector("button.ct-refresh-btn[disabled]");
    private final By refreshButtonReady = By.cssSelector("button.ct-refresh-btn:not([disabled])");
    private final By loadingCommentsToast = By.xpath("//div[contains(@class,'ct-status-toast') and contains(normalize-space(), 'Đang lấy bình luận')]");
    private final By noCommentsToast = By.xpath("//div[contains(@class,'ct-status-toast') and contains(normalize-space(), 'chưa có bình luận')]");
    private final By commentList = By.cssSelector(".ct-list");
    private final By emptyComments = By.cssSelector(".ct-empty-comments");
    private final By searchInput = By.cssSelector("input[type='search'], input[placeholder*='Tìm']");
    private final By reportWrongButtons = By.xpath("//button[normalize-space()='Nhãn này sai']");
    private final By feedbackStatusButtons = By.xpath(
            "//button[normalize-space()='Nhãn này sai' or contains(normalize-space(), 'Đã báo sai (Chờ duyệt)') or contains(normalize-space(), 'Đã từ chối (Gửi lại)')]");
    private final By feedbackModalHeading = By.xpath(
            "//h3[contains(normalize-space(), 'Báo AI dự đoán sai') or contains(normalize-space(), 'góp ý nhãn AI')]");
    private final By feedbackModalNoteTextarea = By.cssSelector("textarea[placeholder*='Đây chỉ là câu đùa']");
    private final By feedbackModalCancelButton = By.xpath("//form//button[normalize-space()='Hủy']");

    public CommentsPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(liveBadge)).isDisplayed();
    }

    public void waitForCommentsToLoad() {
        wait.until(ExpectedConditions.visibilityOfElementLocated(postSelect));
        try {
            new WebDriverWait(driver, Duration.ofSeconds(5)).until(ExpectedConditions.or(
                    ExpectedConditions.presenceOfElementLocated(commentList),
                    ExpectedConditions.presenceOfElementLocated(noCommentsToast)
            ));
        } catch (TimeoutException ignored) {
            // Fall through to ensure loading spinner/toast finished
        }
        wait.until(ExpectedConditions.invisibilityOfElementLocated(loadingCommentsToast));
        wait.until(ExpectedConditions.invisibilityOfElementLocated(refreshButtonLoading));
        wait.until(ExpectedConditions.presenceOfElementLocated(refreshButtonReady));
        wait.until(ExpectedConditions.or(
                ExpectedConditions.presenceOfElementLocated(commentList),
                ExpectedConditions.presenceOfElementLocated(emptyComments)
        ));
    }

    public boolean findPostWithFeedbackButton() {
        waitForCommentsToLoad();
        if (hasAnyFeedbackTriggerButton()) {
            return true;
        }

        WebElement selectEl = driver.findElement(postSelect);
        String currentVal = selectEl.getAttribute("value");
        List<String> prioritizedValues = new ArrayList<>();
        List<String> fallbackValues = new ArrayList<>();
        for (WebElement opt : new Select(selectEl).getOptions()) {
            String val = opt.getAttribute("value");
            String text = opt.getText();
            if (val == null || val.isEmpty() || val.equals(currentVal)) {
                continue;
            }
            if (!text.contains("(0 replies)")) {
                prioritizedValues.add(val);
            } else {
                fallbackValues.add(val);
            }
        }

        List<String> candidates = !prioritizedValues.isEmpty() ? prioritizedValues : fallbackValues;
        int checked = 0;
        for (String val : candidates) {
            if (checked >= 4) {
                break;
            }
            checked++;
            WebElement freshSelect = wait.until(ExpectedConditions.elementToBeClickable(postSelect));
            new Select(freshSelect).selectByValue(val);
            try {
                new WebDriverWait(driver, Duration.ofSeconds(2))
                        .until(ExpectedConditions.presenceOfElementLocated(refreshButtonLoading));
            } catch (TimeoutException ignored) {
                // Fast or cached response may finish before spinner is observed
            }
            waitForCommentsToLoad();
            if (hasAnyFeedbackTriggerButton()) {
                return true;
            }
        }
        return false;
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

    public boolean hasReportWrongButton() {
        return !driver.findElements(reportWrongButtons).isEmpty();
    }

    public boolean hasAnyFeedbackTriggerButton() {
        return !driver.findElements(feedbackStatusButtons).isEmpty();
    }

    public void openFirstFeedbackModal() {
        List<WebElement> buttons = !driver.findElements(reportWrongButtons).isEmpty()
                ? driver.findElements(reportWrongButtons)
                : driver.findElements(feedbackStatusButtons);
        if (buttons.isEmpty()) {
            throw new IllegalStateException("No AI feedback trigger button found on comments page");
        }
        wait.until(ExpectedConditions.elementToBeClickable(buttons.get(0))).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(feedbackModalHeading));
    }

    public boolean isFeedbackModalVisible() {
        List<WebElement> headings = driver.findElements(feedbackModalHeading);
        return !headings.isEmpty() && headings.get(0).isDisplayed();
    }

    public boolean isFeedbackNoteInputVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(feedbackModalNoteTextarea)).isDisplayed();
    }

    public void closeFeedbackModal() {
        wait.until(ExpectedConditions.elementToBeClickable(feedbackModalCancelButton)).click();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(feedbackModalHeading));
    }
}
