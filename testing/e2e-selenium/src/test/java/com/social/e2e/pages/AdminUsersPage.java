package com.social.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.interactions.Actions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.util.List;
import java.util.Locale;

/**
 * Page Object for Admin Users Management page (/#/admin/users).
 */
public class AdminUsersPage {

    private final WebDriver driver;
    private final WebDriverWait wait;

    private final By pageHeading = By.xpath("//span[contains(normalize-space(), 'Quản lý Người dùng')]");
    private final By loadingBanner = By.xpath("//span[contains(normalize-space(), 'Đang tải danh sách người dùng từ database')]");
    private final By emptyState = By.xpath("//p[normalize-space()='Không tìm thấy người dùng nào']");
    private final By userCards = By.xpath("//div[contains(@class,'space-y-1.5')]/div[contains(@class,'rounded-lg') and .//button[contains(normalize-space(), 'Chi tiết')]]");
    private final By searchInput = By.cssSelector("input[placeholder*='Tìm theo tên']");
    private final By statusSelect = By.xpath("//select[option[@value='BLOCKED']]");
    private final By vipSelect = By.xpath("//select[option[@value='VIP']]");
    private final By pageSizeSelect = By.cssSelector("select[title='Số user mỗi trang']");
    private final By paginationSummary = By.xpath("//span[contains(normalize-space(), 'Hiển thị') and contains(normalize-space(), 'user')]");
    private final By nextPageButton = By.cssSelector("button[title='Trang sau']");
    private final By prevPageButton = By.cssSelector("button[title='Trang trước']");
    private final By lockButtons = By.xpath("//button[.//span[normalize-space()='Khóa']]");
    private final By lockModalHeading = By.xpath("//span[normalize-space()='Khóa Tài khoản']");
    private final By lockReasonInput = By.cssSelector("input[placeholder*='Vi phạm quy chuẩn']");
    private final By lockConfirmButton = By.xpath("//button[.//span[normalize-space()='Xác nhận khóa']]");
    private final By lockModalCancelButton = By.xpath("//div[contains(@class,'fixed')]//button[normalize-space()='Hủy']");
    private final By unlockButtons = By.xpath("//button[.//span[normalize-space()='Mở khóa']]");
    private final By unlockConfirmModal = By.xpath("//div[contains(@class,'fixed') and .//span[normalize-space()='Xác nhận mở khóa']]");
    private final By unlockConfirmButton = By.xpath("//div[contains(@class,'fixed')]//button[contains(normalize-space(), 'Xác nhận mở khóa')]");
    private final By blockedBadges = By.cssSelector("[data-testid='blocked-status-badge']");
    private final By blockedTooltips = By.cssSelector("[data-testid='blocked-status-tooltip']");
    private final By backButton = By.cssSelector("button[title='Quay lại Dashboard']");

    public AdminUsersPage(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public boolean isLoaded() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(pageHeading)).isDisplayed();
    }

    public void waitForLoadingComplete() {
        wait.until(ExpectedConditions.invisibilityOfElementLocated(loadingBanner));
        wait.until(ExpectedConditions.or(
                ExpectedConditions.presenceOfElementLocated(userCards),
                ExpectedConditions.presenceOfElementLocated(emptyState)
        ));
    }

    public boolean hasUsers() {
        return !driver.findElements(userCards).isEmpty();
    }

    public boolean isEmptyStateVisible() {
        List<WebElement> empty = driver.findElements(emptyState);
        return !empty.isEmpty() && empty.get(0).isDisplayed();
    }

    public boolean firstUserCardHasExpectedInfo() {
        List<WebElement> cards = driver.findElements(userCards);
        if (cards.isEmpty()) {
            return false;
        }
        String text = cards.get(0).getText();
        boolean hasStatus = text.contains("Hoạt động") || text.contains("Đang bị khóa");
        boolean hasJoined = text.contains("Tham gia:");
        boolean hasHandle = text.contains("@");
        boolean hasAction = text.contains("Chi tiết");
        return hasStatus && hasJoined && hasHandle && hasAction;
    }

    public String getFirstUserSearchableHandle() {
        List<WebElement> cards = driver.findElements(userCards);
        if (cards.isEmpty()) {
            return "";
        }
        for (String line : cards.get(0).getText().split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("@") && trimmed.length() > 2) {
                return trimmed.substring(1);
            }
        }
        return "";
    }

    public boolean allDisplayedUsersContain(String keyword) {
        String lower = keyword.toLowerCase(Locale.ROOT);
        for (WebElement card : driver.findElements(userCards)) {
            if (!card.getText().toLowerCase(Locale.ROOT).contains(lower)) {
                return false;
            }
        }
        return true;
    }

    public boolean allDisplayedUsersHaveStatus(String statusText) {
        for (WebElement card : driver.findElements(userCards)) {
            if (!card.getText().contains(statusText)) {
                return false;
            }
        }
        return true;
    }

    public void search(String keyword) {
        WebElement input = wait.until(ExpectedConditions.visibilityOfElementLocated(searchInput));
        input.clear();
        if (!keyword.isEmpty()) {
            input.sendKeys(keyword);
        }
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

    public void selectPageSize(String value) {
        WebElement selectEl = wait.until(ExpectedConditions.visibilityOfElementLocated(pageSizeSelect));
        new Select(selectEl).selectByValue(value);
    }

    public String getPaginationSummaryText() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(paginationSummary)).getText();
    }

    public boolean canGoToNextPage() {
        List<WebElement> buttons = driver.findElements(nextPageButton);
        return !buttons.isEmpty() && buttons.get(0).isEnabled();
    }

    public void goToNextPage() {
        wait.until(ExpectedConditions.elementToBeClickable(nextPageButton)).click();
    }

    public void goToPrevPage() {
        wait.until(ExpectedConditions.elementToBeClickable(prevPageButton)).click();
    }

    public boolean hasLockableUser() {
        return !driver.findElements(lockButtons).isEmpty();
    }

    public void openFirstLockModal() {
        List<WebElement> buttons = driver.findElements(lockButtons);
        if (buttons.isEmpty()) {
            throw new IllegalStateException("No active user with Lock button found");
        }
        wait.until(ExpectedConditions.elementToBeClickable(buttons.get(0))).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(lockModalHeading));
    }

    public boolean isLockModalWithDurationsAndReasonVisible() {
        boolean heading = !driver.findElements(lockModalHeading).isEmpty()
                && driver.findElement(lockModalHeading).isDisplayed();
        boolean d1 = !driver.findElements(By.xpath("//button[.//div[normalize-space()='1 Ngày']]")).isEmpty();
        boolean d7 = !driver.findElements(By.xpath("//button[.//div[normalize-space()='7 Ngày']]")).isEmpty();
        boolean d30 = !driver.findElements(By.xpath("//button[.//div[normalize-space()='30 Ngày']]")).isEmpty();
        boolean dPerm = !driver.findElements(By.xpath("//button[.//div[normalize-space()='Đến khi mở lại']]")).isEmpty();
        boolean reason = !driver.findElements(lockReasonInput).isEmpty()
                && driver.findElement(lockReasonInput).isDisplayed();
        return heading && d1 && d7 && d30 && dPerm && reason;
    }

    public void closeLockModal() {
        wait.until(ExpectedConditions.elementToBeClickable(lockModalCancelButton)).click();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(lockModalHeading));
    }

    public boolean hasBlockedUsers() {
        return !driver.findElements(blockedBadges).isEmpty();
    }

    public String hoverFirstBlockedBadgeAndGetTooltipText() {
        List<WebElement> badges = driver.findElements(blockedBadges);
        if (badges.isEmpty()) {
            return "";
        }
        new Actions(driver).moveToElement(badges.get(0)).perform();
        WebElement tooltip = wait.until(ExpectedConditions.visibilityOfElementLocated(blockedTooltips));
        return tooltip.getText();
    }

    public void lockFirstActiveUser(String durationLabel, String reason) {
        openFirstLockModal();
        By durationBtn = By.xpath("//button[.//div[normalize-space()='" + durationLabel + "']]");
        wait.until(ExpectedConditions.elementToBeClickable(durationBtn)).click();
        WebElement reasonEl = wait.until(ExpectedConditions.visibilityOfElementLocated(lockReasonInput));
        reasonEl.clear();
        reasonEl.sendKeys(reason);
        wait.until(ExpectedConditions.elementToBeClickable(lockConfirmButton)).click();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(lockModalHeading));
        waitForLoadingComplete();
    }

    public void unlockFirstBlockedUser() {
        List<WebElement> buttons = driver.findElements(unlockButtons);
        if (buttons.isEmpty()) {
            throw new IllegalStateException("No blocked user with Unlock button found");
        }
        wait.until(ExpectedConditions.elementToBeClickable(buttons.get(0))).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(unlockConfirmModal));
        wait.until(ExpectedConditions.elementToBeClickable(unlockConfirmButton)).click();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(unlockConfirmModal));
        waitForLoadingComplete();
    }

    public void goBackToDashboard() {
        wait.until(ExpectedConditions.elementToBeClickable(backButton)).click();
    }
}
