package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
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
    private final By explainButtons = By.xpath("//button[normalize-space()='Giải thích AI']");
    private final By explainModalDialog = By.cssSelector("[role='dialog'][aria-label='Giải thích dự đoán AI']");
    private final By explainModalHeading = By.cssSelector(".exm-title");
    private final By explainModalLoading = By.cssSelector(".exm-loading");
    private final By explainModalTabs = By.cssSelector(".exm-tabs .exm-tab");
    private final By explainHighlightedText = By.cssSelector(".exm-highlighted-text");
    private final By explainSoftmaxRows = By.cssSelector(".exm-prob-list .exm-prob-row");
    private final By explainCloseButton = By.cssSelector(".exm-close");
    private final By analyzedLabelBadges = By.cssSelector(".rc-metric-item .rc-seg.active");
    private final By analyzedScorePercentages = By.cssSelector(".rc-metric-item .rc-metric-pct");
    private final By toggleRepliesButtons = By.cssSelector(".rc-toggle-replies-btn");
    private final By nestedContainers = By.cssSelector(".rc-nested-container");
    private final By childReplyCards = By.cssSelector(".rc-nested-container .rc-child-wrap .rc-child-card");
    private final By commentAvatars = By.cssSelector(".rc-avatar-container");
    private final By commentUsernames = By.cssSelector(".rc-username");
    private final By emptyCommentsTitle = By.cssSelector(".ct-empty-comments .ct-empty-title");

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
        return findPostWithMatchingElements(feedbackStatusButtons);
    }

    public boolean findPostWithExplainButton() {
        return findPostWithMatchingElements(explainButtons);
    }

    private boolean findPostWithMatchingElements(By targetLocator) {
        waitForCommentsToLoad();
        if (!driver.findElements(targetLocator).isEmpty()) {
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
            selectPostByValue(val);
            if (!driver.findElements(targetLocator).isEmpty()) {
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
        WebElement target = buttons.get(0);
        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", target);
        wait.until(ExpectedConditions.elementToBeClickable(target)).click();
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

    public void openFirstExplainModal() {
        List<WebElement> buttons = driver.findElements(explainButtons);
        if (buttons.isEmpty()) {
            throw new IllegalStateException("No 'Giải thích AI' button found on comments page");
        }
        WebElement target = buttons.get(0);
        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", target);
        wait.until(ExpectedConditions.elementToBeClickable(target)).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(explainModalDialog));
        wait.until(ExpectedConditions.invisibilityOfElementLocated(explainModalLoading));
        wait.until(ExpectedConditions.visibilityOfElementLocated(explainHighlightedText));
    }

    public boolean isExplainModalVisible() {
        List<WebElement> dialogs = driver.findElements(explainModalDialog);
        return !dialogs.isEmpty() && dialogs.get(0).isDisplayed();
    }

    public String getExplainModalTitle() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(explainModalHeading)).getText();
    }

    public void selectExplainTab(String tabLabel) {
        By tab = By.xpath("//div[contains(@class,'exm-tabs')]//button[contains(normalize-space(), '" + tabLabel + "')]");
        WebElement el = wait.until(ExpectedConditions.elementToBeClickable(tab));
        el.click();
    }

    public boolean isExplainTabActive(String tabLabel) {
        By tab = By.xpath("//div[contains(@class,'exm-tabs')]//button[contains(normalize-space(), '" + tabLabel + "')]");
        String cls = wait.until(ExpectedConditions.visibilityOfElementLocated(tab)).getAttribute("class");
        return cls != null && cls.contains("exm-tab--active");
    }

    public int getExplainTabCount() {
        return driver.findElements(explainModalTabs).size();
    }

    public boolean isExplainHighlightedTextVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(explainHighlightedText)).isDisplayed();
    }

    public int getExplainSoftmaxRowCount() {
        return driver.findElements(explainSoftmaxRows).size();
    }

    public void closeExplainModal() {
        wait.until(ExpectedConditions.elementToBeClickable(explainCloseButton)).click();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(explainModalDialog));
    }

    public boolean hasAnalyzedLabelBadgesAndScores() {
        List<WebElement> badges = driver.findElements(analyzedLabelBadges);
        List<WebElement> scores = driver.findElements(analyzedScorePercentages);
        return !badges.isEmpty() && !scores.isEmpty()
                && scores.get(0).getText().contains("%");
    }

    public boolean findPostWithZeroReplies() {
        waitForCommentsToLoad();
        WebElement selectEl = driver.findElement(postSelect);
        String currentVal = selectEl.getAttribute("value");
        Select select = new Select(selectEl);
        for (WebElement opt : select.getOptions()) {
            String val = opt.getAttribute("value");
            if (val != null && !val.isEmpty() && opt.getText().contains("(0 replies)")) {
                if (!val.equals(currentVal)) {
                    selectPostByValue(val);
                }
                return true;
            }
        }
        return false;
    }

    public boolean isZeroCommentsEmptyStateVisible() {
        List<WebElement> titles = driver.findElements(emptyCommentsTitle);
        return !titles.isEmpty() && titles.get(0).isDisplayed()
                && titles.get(0).getText().contains("Chưa có bình luận nào");
    }

    public boolean findAndVerifyNestedReplyTree() {
        waitForCommentsToLoad();
        if (expandAndCheckNestedTreeOnCurrentPost()) {
            return true;
        }

        WebElement selectEl = driver.findElement(postSelect);
        String currentVal = selectEl.getAttribute("value");
        List<String> candidates = new ArrayList<>();
        for (WebElement opt : new Select(selectEl).getOptions()) {
            String val = opt.getAttribute("value");
            if (val != null && !val.isEmpty() && !val.equals(currentVal) && !opt.getText().contains("(0 replies)")) {
                candidates.add(val);
            }
        }

        int checked = 0;
        for (String val : candidates) {
            if (checked >= 4) {
                break;
            }
            checked++;
            selectPostByValue(val);
            if (expandAndCheckNestedTreeOnCurrentPost()) {
                return true;
            }
        }
        return false;
    }

    private void selectPostByValue(String val) {
        WebElement freshSelect = wait.until(ExpectedConditions.elementToBeClickable(postSelect));
        new Select(freshSelect).selectByValue(val);
        try {
            new WebDriverWait(driver, Duration.ofSeconds(2))
                    .until(ExpectedConditions.presenceOfElementLocated(refreshButtonLoading));
        } catch (TimeoutException ignored) {
            // Fast response may complete before spinner appears
        }
        waitForCommentsToLoad();
    }

    private boolean expandAndCheckNestedTreeOnCurrentPost() {
        if (driver.findElements(nestedContainers).isEmpty() && !driver.findElements(toggleRepliesButtons).isEmpty()) {
            wait.until(ExpectedConditions.elementToBeClickable(driver.findElements(toggleRepliesButtons).get(0))).click();
            wait.until(ExpectedConditions.presenceOfElementLocated(nestedContainers));
        }
        List<WebElement> nested = driver.findElements(nestedContainers);
        List<WebElement> children = driver.findElements(childReplyCards);
        List<WebElement> avatars = driver.findElements(commentAvatars);
        List<WebElement> usernames = driver.findElements(commentUsernames);
        return !nested.isEmpty() && !children.isEmpty() && !avatars.isEmpty() && !usernames.isEmpty()
                && children.get(0).isDisplayed();
    }
}
