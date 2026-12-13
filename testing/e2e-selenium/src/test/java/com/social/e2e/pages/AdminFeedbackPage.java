package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.util.List;

/**
 * Page Object for Admin AI Feedback & PhoBERT Dataset page (/#/admin/feedback).
 */
public class AdminFeedbackPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By pageHeading = By.xpath("//h1[contains(normalize-space(), 'Kiểm duyệt Phản hồi AI')]");
    private final By backButton = By.cssSelector("button[title='Quay lại Dashboard']");
    private final By refreshButton = By.xpath("//button[contains(normalize-space(), 'Làm mới')]");
    private final By searchInput = By.cssSelector("input[placeholder*='Tìm nội dung bình luận']");

    private final By toxicityCsvButton = By.xpath("//button[contains(normalize-space(), 'Toxicity CSV')]");
    private final By hateSpeechCsvButton = By.xpath("//button[contains(normalize-space(), 'Hate Speech CSV')]");
    private final By sentimentCsvButton = By.xpath("//button[contains(normalize-space(), 'Sentiment CSV')]");
    private final By jsonExportButton = By.xpath("//button[contains(normalize-space(), 'JSON tổng hợp')]");

    private final By loadingCell = By.xpath("//td[contains(normalize-space(), 'Đang tải dữ liệu...')]");
    private final By emptyCell = By.xpath("//td[contains(normalize-space(), 'Chưa có phản hồi nào phù hợp bộ lọc')]");
    private final By errorBanner = By.xpath("//div[contains(@class, 'bg-red-500/15') and contains(@class, 'text-red-300')]");

    private final By editButtons = By.cssSelector("tbody tr button[title='Chỉnh lại nhãn trước khi duyệt']");
    private final By editModalHeading = By.xpath("//h3[contains(normalize-space(), 'Chỉnh sửa nhãn & Duyệt')]");
    private final By editModalCancelButton = By.xpath(
            "//h3[contains(normalize-space(), 'Chỉnh sửa nhãn & Duyệt')]/ancestor::div[contains(@class,'rounded-xl')]//button[normalize-space()='Hủy']");

    public AdminFeedbackPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(pageHeading)).isDisplayed();
    }

    public void waitForLoadingComplete() {
        wait.until(ExpectedConditions.invisibilityOfElementLocated(loadingCell));
        wait.until(ExpectedConditions.or(
                ExpectedConditions.presenceOfElementLocated(editButtons),
                ExpectedConditions.presenceOfElementLocated(emptyCell),
                ExpectedConditions.presenceOfElementLocated(errorBanner)
        ));
    }

    public boolean areSummaryCardsVisible() {
        String[] titles = {
                "Tổng phản hồi",
                "Chờ duyệt (PENDING)",
                "Đã duyệt (APPROVED)",
                "Từ chối (REJECTED)"
        };
        for (String title : titles) {
            By cardLocator = By.xpath("//div[contains(normalize-space(), '" + title + "')]");
            if (!wait.until(ExpectedConditions.visibilityOfElementLocated(cardLocator)).isDisplayed()) {
                return false;
            }
        }
        return true;
    }

    public boolean areExportButtonsVisible() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(toxicityCsvButton)).isDisplayed()
                && wait.until(ExpectedConditions.visibilityOfElementLocated(hateSpeechCsvButton)).isDisplayed()
                && wait.until(ExpectedConditions.visibilityOfElementLocated(sentimentCsvButton)).isDisplayed()
                && wait.until(ExpectedConditions.visibilityOfElementLocated(jsonExportButton)).isDisplayed();
    }

    public void selectStatusTab(String label) {
        By tabLocator = By.xpath("//button[normalize-space()='" + label + "']");
        wait.until(ExpectedConditions.elementToBeClickable(tabLocator)).click();
        waitForLoadingComplete();
    }

    public boolean isStatusTabActive(String label) {
        By activeTab = By.xpath("//button[normalize-space()='" + label + "' and contains(@class, 'text-[#4cd7f6]')]");
        return wait.until(ExpectedConditions.visibilityOfElementLocated(activeTab)).isDisplayed();
    }

    public void search(String keyword) {
        WebElement input = wait.until(ExpectedConditions.visibilityOfElementLocated(searchInput));
        input.clear();
        if (keyword != null && !keyword.isEmpty()) {
            input.sendKeys(keyword);
        }
        waitForLoadingComplete();
    }

    public String getSearchValue() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(searchInput)).getAttribute("value");
    }

    public void clickRefresh() {
        wait.until(ExpectedConditions.elementToBeClickable(refreshButton)).click();
        waitForLoadingComplete();
    }

    public boolean hasErrorBanner() {
        return !driver.findElements(errorBanner).isEmpty();
    }

    public boolean isEmptyStateVisible() {
        return !driver.findElements(emptyCell).isEmpty();
    }

    public boolean hasFeedbackRows() {
        return !driver.findElements(editButtons).isEmpty();
    }

    public void openFirstEditModal() {
        List<WebElement> buttons = driver.findElements(editButtons);
        if (buttons.isEmpty()) {
            throw new IllegalStateException("No feedback rows available to edit");
        }
        wait.until(ExpectedConditions.elementToBeClickable(buttons.get(0))).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(editModalHeading));
    }

    public boolean isEditModalVisible() {
        List<WebElement> headings = driver.findElements(editModalHeading);
        return !headings.isEmpty() && headings.get(0).isDisplayed();
    }

    public void closeEditModal() {
        wait.until(ExpectedConditions.elementToBeClickable(editModalCancelButton)).click();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(editModalHeading));
    }

    public void goBackToDashboard() {
        wait.until(ExpectedConditions.elementToBeClickable(backButton)).click();
    }
}
