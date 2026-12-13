package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;
import java.util.List;

/**
 * Page Object for Statistics, Post Comparison & Toxic Heatmap views (/#/statistics).
 */
public class StatisticsPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By heroTitle = By.cssSelector("h2.st-hero-title");
    private final By exportButtons = By.xpath("//button[contains(normalize-space(), 'CSV') or contains(normalize-space(), 'JSON') or contains(normalize-space(), 'Excel') or contains(normalize-space(), 'Xuất')]");

    // Post Comparison subtab locators
    private final By compareWrap = By.cssSelector(".pc-wrap");
    private final By compareCoverage = By.cssSelector(".pc-coverage");
    private final By compareFormulaButton = By.xpath("//div[contains(@class,'pc-toolbar-actions')]//button[contains(normalize-space(), 'Công thức')]");
    private final By compareFormulaBox = By.cssSelector(".pc-formula-box");
    private final By compareEmptyState = By.cssSelector(".pc-empty-state");
    private final By compareRankingSection = By.cssSelector(".pc-ranking-section");
    private final By compareTableRows = By.cssSelector(".pc-table tbody tr");
    private final By compareSearchInput = By.cssSelector(".pc-search-input");
    private final By compareHideUnderFiveCheckbox = By.cssSelector(".pc-filter-check input[type='checkbox']");
    private final By compareEmptyNotice = By.cssSelector(".pc-ranking-section .st-empty");

    // Toxic Heatmap subtab locators
    private final By heatmapWrap = By.cssSelector(".hm-wrap");
    private final By heatmapTimezoneLabel = By.cssSelector(".hm-tz-label");
    private final By heatmapEmptyCard = By.cssSelector(".hm-empty-card");
    private final By heatmapMatrixSection = By.cssSelector(".hm-matrix-section");
    private final By heatmapHourHeaders = By.cssSelector(".hm-hour-headers .hm-hour-label");
    private final By heatmapCells = By.cssSelector(".hm-cells-row .hm-cell");
    private final By heatmapInspector = By.cssSelector(".hm-inspector");
    private final By heatmapPinBadge = By.cssSelector(".hm-pin-badge");

    public StatisticsPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(heroTitle)).isDisplayed();
    }

    public String getTitleText() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(heroTitle)).getText();
    }

    public int getExportButtonCount() {
        return driver.findElements(exportButtons).size();
    }

    public void switchSubTab(String label) {
        By tab = By.xpath("//div[contains(@class,'st-subtabs')]//button[@role='tab' and normalize-space()='" + label + "']");
        WebElement el = wait.until(ExpectedConditions.elementToBeClickable(tab));
        scrollToCenter(el);
        el.click();
    }

    public boolean isSubTabSelected(String label) {
        By tab = By.xpath("//div[contains(@class,'st-subtabs')]//button[@role='tab' and normalize-space()='" + label + "']");
        return "true".equals(wait.until(ExpectedConditions.visibilityOfElementLocated(tab)).getAttribute("aria-selected"));
    }

    // ==================== COMPARE VIEW ====================

    public void waitForComparisonLoaded() {
        WebDriverWait slowWait = new WebDriverWait(driver, Duration.ofSeconds(45));
        slowWait.until(ExpectedConditions.visibilityOfElementLocated(compareWrap));
        slowWait.until(ExpectedConditions.or(
                ExpectedConditions.visibilityOfElementLocated(compareRankingSection),
                ExpectedConditions.visibilityOfElementLocated(compareEmptyState)
        ));
    }

    public String getCoverageText() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(compareCoverage)).getText();
    }

    public void toggleFormula() {
        WebElement btn = wait.until(ExpectedConditions.elementToBeClickable(compareFormulaButton));
        scrollToCenter(btn);
        btn.click();
    }

    public boolean isFormulaBoxVisible() {
        List<WebElement> boxes = driver.findElements(compareFormulaBox);
        return !boxes.isEmpty() && boxes.get(0).isDisplayed();
    }

    public boolean hasComparisonData() {
        return !driver.findElements(compareRankingSection).isEmpty();
    }

    public void selectSortPill(String label) {
        By pill = By.xpath("//div[contains(@class,'pc-sort-pills')]//button[normalize-space()='" + label + "']");
        WebElement el = wait.until(ExpectedConditions.elementToBeClickable(pill));
        scrollToCenter(el);
        el.click();
    }

    public boolean isSortPillActive(String label) {
        By pill = By.xpath("//div[contains(@class,'pc-sort-pills')]//button[normalize-space()='" + label + "']");
        String cls = wait.until(ExpectedConditions.visibilityOfElementLocated(pill)).getAttribute("class");
        return cls != null && cls.contains("pc-sort-pill--active");
    }

    public void searchComparison(String keyword) {
        WebElement input = wait.until(ExpectedConditions.visibilityOfElementLocated(compareSearchInput));
        scrollToCenter(input);
        input.sendKeys(org.openqa.selenium.Keys.chord(org.openqa.selenium.Keys.CONTROL, "a"));
        input.sendKeys(org.openqa.selenium.Keys.BACK_SPACE);
        if (keyword != null && !keyword.isEmpty()) {
            input.sendKeys(keyword);
        }
    }

    public String getComparisonSearchValue() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(compareSearchInput)).getAttribute("value");
    }

    public int getComparisonRowCount() {
        return driver.findElements(compareTableRows).size();
    }

    public boolean isComparisonEmptyFilterMessageVisible() {
        List<WebElement> notices = driver.findElements(compareEmptyNotice);
        return !notices.isEmpty() && notices.get(0).isDisplayed();
    }

    public void toggleHideUnderFiveReplies() {
        WebElement checkbox = wait.until(ExpectedConditions.presenceOfElementLocated(compareHideUnderFiveCheckbox));
        scrollToCenter(checkbox);
        checkbox.click();
    }

    public boolean isHideUnderFiveRepliesChecked() {
        return wait.until(ExpectedConditions.presenceOfElementLocated(compareHideUnderFiveCheckbox)).isSelected();
    }

    // ==================== HEATMAP VIEW ====================

    public void waitForHeatmapLoaded() {
        WebDriverWait slowWait = new WebDriverWait(driver, Duration.ofSeconds(45));
        slowWait.until(ExpectedConditions.visibilityOfElementLocated(heatmapWrap));
        slowWait.until(ExpectedConditions.or(
                ExpectedConditions.visibilityOfElementLocated(heatmapMatrixSection),
                ExpectedConditions.visibilityOfElementLocated(heatmapEmptyCard)
        ));
    }

    public String getTimezoneLabelText() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(heatmapTimezoneLabel)).getText();
    }

    public boolean hasHeatmapData() {
        return !driver.findElements(heatmapMatrixSection).isEmpty();
    }

    public void selectDayRange(String label) {
        By btn = By.xpath("//div[@aria-label='Lọc khoảng thời gian']//button[normalize-space()='" + label + "']");
        WebElement el = wait.until(ExpectedConditions.elementToBeClickable(btn));
        scrollToCenter(el);
        el.click();
        waitForHeatmapLoaded();
    }

    public boolean isDayRangeActive(String label) {
        By btn = By.xpath("//div[@aria-label='Lọc khoảng thời gian']//button[normalize-space()='" + label + "']");
        String cls = wait.until(ExpectedConditions.visibilityOfElementLocated(btn)).getAttribute("class");
        return cls != null && cls.contains("hm-pill-btn--active");
    }

    public void selectMetric(String label) {
        By btn = By.xpath("//div[@aria-label='Chỉ số màu bản đồ nhiệt']//button[normalize-space()='" + label + "']");
        WebElement el = wait.until(ExpectedConditions.elementToBeClickable(btn));
        scrollToCenter(el);
        el.click();
    }

    public boolean isMetricActive(String label) {
        By btn = By.xpath("//div[@aria-label='Chỉ số màu bản đồ nhiệt']//button[normalize-space()='" + label + "']");
        String cls = wait.until(ExpectedConditions.visibilityOfElementLocated(btn)).getAttribute("class");
        return cls != null && cls.contains("hm-pill-btn--active");
    }

    public void selectGranularity(String label) {
        By btn = By.xpath("//div[@aria-label='Độ chia khung giờ']//button[normalize-space()='" + label + "']");
        WebElement el = wait.until(ExpectedConditions.elementToBeClickable(btn));
        scrollToCenter(el);
        el.click();
    }

    public int getHeatmapColumnHeaderCount() {
        return driver.findElements(heatmapHourHeaders).size();
    }

    public int getHeatmapCellCount() {
        return driver.findElements(heatmapCells).size();
    }

    public void pinFirstCell() {
        List<WebElement> cells = driver.findElements(heatmapCells);
        if (cells.isEmpty()) {
            throw new IllegalStateException("No heatmap cells found");
        }
        WebElement target = cells.get(0);
        scrollToCenter(target);
        wait.until(ExpectedConditions.elementToBeClickable(target)).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(heatmapPinBadge));
    }

    public boolean isInspectorVisible() {
        List<WebElement> list = driver.findElements(heatmapInspector);
        return !list.isEmpty() && list.get(0).isDisplayed();
    }

    public boolean isPinnedBadgeVisible() {
        List<WebElement> list = driver.findElements(heatmapPinBadge);
        return !list.isEmpty() && list.get(0).isDisplayed();
    }

    public void unpinCell() {
        WebElement badge = wait.until(ExpectedConditions.elementToBeClickable(heatmapPinBadge));
        scrollToCenter(badge);
        badge.click();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(heatmapPinBadge));
    }

    private void scrollToCenter(WebElement element) {
        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", element);
    }
}
