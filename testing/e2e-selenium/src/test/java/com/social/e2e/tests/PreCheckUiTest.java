package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.PreCheckPage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PreCheckUiTest extends BaseUiTest {

    @Test
    @Tag("ci-ui")
    @DisplayName("Chuyển hướng về /login khi truy cập /pre-check mà chưa đăng nhập")
    void shouldRedirectToLoginWhenUnauthenticated() {
        openHashRoute("/pre-check");

        waitForUrlContains("/login");
        assertTrue(driver.getCurrentUrl().contains("/login"),
                "Unauthenticated user should be redirected to /login");
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Hiển thị trang Kiểm tra bài viết, chuyển loại và chặn kiểm tra khi rỗng")
    void shouldDisplayPreCheckUiSwitchTypeAndDisableEmptySubmit() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/pre-check");

        PreCheckPage preCheckPage = new PreCheckPage(driver, wait);
        assertTrue(preCheckPage.isLoaded(), "Pre-check hero title should be visible");
        assertTrue(preCheckPage.getHeroTitleText().contains("Kiểm tra an toàn"));
        assertFalse(preCheckPage.isCheckButtonEnabled(), "Check button should be disabled when draft is empty");

        preCheckPage.selectTargetType("Bình luận / Reply");
        assertTrue(preCheckPage.isTargetTypeActive("Bình luận / Reply"));
        preCheckPage.selectTargetType("Bài viết mới");
        assertTrue(preCheckPage.isTargetTypeActive("Bài viết mới"));
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Kiểm tra mẫu an toàn và mẫu rủi ro cao hiển thị điểm và phân tích 3 tác vụ")
    void shouldAnalyzeSafeAndHighRiskSamplesAndShowTaskBreakdown() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/pre-check");

        PreCheckPage preCheckPage = new PreCheckPage(driver, wait);
        assertTrue(preCheckPage.isLoaded());

        preCheckPage.clickSample("Mẫu an toàn");
        assertTrue(preCheckPage.getBannerText().contains("AN TOÀN ĐỂ ĐĂNG"),
                "Safe sample should yield AN TOÀN ĐỂ ĐĂNG banner");
        assertTrue(preCheckPage.getSafetyScore() >= 70, "Safe sample should have high safety score");
        assertTrue(preCheckPage.isPreviewBoxVisible());
        assertEquals(3, preCheckPage.getTaskMiniCardCount(), "Should show 3 task breakdown cards");

        preCheckPage.clickSample("Mẫu rủi ro cao");
        assertTrue(preCheckPage.getBannerText().contains("RỦI RO CAO") || preCheckPage.getBannerText().contains("CẦN CÂN NHẮC"),
                "High-risk sample should show risk warning banner");
        assertTrue(preCheckPage.getSafetyScore() < 80, "High-risk sample should score lower than safe sample");
        assertTrue(preCheckPage.hasSuggestions(), "High-risk sample should provide rewrite suggestions");
    }

    @Test
    @Tag("user-auth")
    @DisplayName("[Đã đăng nhập] Áp dụng gợi ý viết lại, lưu lịch sử kiểm tra và xóa nháp/lịch sử")
    void shouldApplySuggestionManageHistoryAndClearDraft() {
        Assumptions.assumeTrue(isAuthenticatedSession(), "Cần -DdebuggerAddress hoặc -DsessionCookie để chạy test đã đăng nhập");
        openHashRoute("/pre-check");

        PreCheckPage preCheckPage = new PreCheckPage(driver, wait);
        assertTrue(preCheckPage.isLoaded());

        preCheckPage.clickSample("Mẫu rủi ro cao");
        String beforeApply = preCheckPage.getDraftText();
        assertTrue(preCheckPage.hasSuggestions(), "Rewrite suggestions should appear for high-risk sample");

        preCheckPage.applyFirstSuggestion();
        String afterApply = preCheckPage.getDraftText();
        assertFalse(afterApply.equals(beforeApply), "Draft text should update after applying rewrite suggestion");
        assertTrue(preCheckPage.getHistoryCount() >= 1, "Recent check history should store analyzed entries");

        preCheckPage.clearDraft();
        assertEquals("", preCheckPage.getDraftText(), "Draft should be empty after clicking Xóa nháp");
        preCheckPage.clearHistory();
        assertEquals(0, preCheckPage.getHistoryCount(), "History list should be empty after clicking Xóa lịch sử");
    }
}
