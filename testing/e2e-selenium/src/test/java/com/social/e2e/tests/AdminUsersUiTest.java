package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.AdminLoginPage;
import com.social.e2e.pages.AdminUsersPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.Keys;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminUsersUiTest extends BaseUiTest {

    private AdminUsersPage loginAndOpenUsersPage() {
        openHashRoute("/admin/login");
        AdminLoginPage loginPage = new AdminLoginPage(driver, wait);
        loginPage.login("admin", "admin123");
        waitForUrlContains("/admin/dashboard");

        openHashRoute("/admin/users");
        AdminUsersPage usersPage = new AdminUsersPage(driver, wait);
        assertTrue(usersPage.isLoaded(), "Admin users page heading should be visible");
        usersPage.waitForLoadingComplete();
        return usersPage;
    }

    @Test
    @DisplayName("Đăng nhập Admin và hiển thị đầy đủ danh sách Quản lý Người dùng")
    void shouldLoadAdminUsersPageAfterLogin() {
        AdminUsersPage usersPage = loginAndOpenUsersPage();
        assertTrue(usersPage.hasUsers() || usersPage.isEmptyStateVisible(),
                "Users list or empty state should render after loading");
        if (usersPage.hasUsers()) {
            assertTrue(usersPage.firstUserCardHasExpectedInfo(),
                    "User card should display username/handle, status, join date, and action button");
        }
    }

    @Test
    @DisplayName("Tìm kiếm và lọc người dùng theo trạng thái (ACTIVE / BLOCKED) & gói VIP")
    void shouldFilterAndSearchUsers() {
        AdminUsersPage usersPage = loginAndOpenUsersPage();

        if (usersPage.hasUsers()) {
            String handle = usersPage.getFirstUserSearchableHandle();
            if (!handle.isEmpty()) {
                usersPage.search(handle);
                assertEquals(handle, usersPage.getSearchValue());
                assertTrue(usersPage.hasUsers(), "Matching user should remain visible when searching by handle");
                assertTrue(usersPage.allDisplayedUsersContain(handle),
                        "All displayed users should match search keyword");
                usersPage.search(Keys.chord(Keys.CONTROL, "a") + Keys.BACK_SPACE);
            }
        }

        usersPage.selectStatus("BLOCKED");
        assertTrue(usersPage.isEmptyStateVisible() || usersPage.allDisplayedUsersHaveStatus("Đang bị khóa"),
                "Filtering by BLOCKED should only show blocked users or empty state");

        usersPage.selectStatus("ACTIVE");
        assertTrue(usersPage.isEmptyStateVisible() || usersPage.allDisplayedUsersHaveStatus("Hoạt động"),
                "Filtering by ACTIVE should only show active users or empty state");

        usersPage.selectVipFilter("VIP");
        usersPage.selectStatus("ALL");
        usersPage.selectVipFilter("ALL");
        assertTrue(usersPage.isLoaded());
    }

    @Test
    @DisplayName("Mở và đóng modal Khóa tài khoản trên trang Quản lý Người dùng")
    void shouldOpenAndCancelLockUserModal() {
        AdminUsersPage usersPage = loginAndOpenUsersPage();
        usersPage.selectStatus("ACTIVE");

        if (usersPage.hasLockableUser()) {
            usersPage.openFirstLockModal();
            assertTrue(usersPage.isLockModalWithDurationsAndReasonVisible(),
                    "Lock modal should show 4 durations and reason input");

            usersPage.closeLockModal();
            assertTrue(usersPage.isLoaded(), "Page should stay loaded after cancelling lock modal");
        }
        assertFalse(usersPage.getSearchValue().contains("error"));
    }

    @Test
    @DisplayName("Kiểm tra phân trang danh sách người dùng nếu có nhiều hơn 1 trang")
    void shouldPaginateUsersWhenMultiplePagesExist() {
        AdminUsersPage usersPage = loginAndOpenUsersPage();
        if (usersPage.hasUsers()) {
            usersPage.selectPageSize("5");
            String firstPageSummary = usersPage.getPaginationSummaryText();
            if (usersPage.canGoToNextPage()) {
                usersPage.goToNextPage();
                String secondPageSummary = usersPage.getPaginationSummaryText();
                assertNotEquals(firstPageSummary, secondPageSummary,
                        "Pagination range text should change on page 2");
                usersPage.goToPrevPage();
                assertEquals(firstPageSummary, usersPage.getPaginationSummaryText(),
                        "Pagination range text should restore on page 1");
            }
        }
    }

    @Test
    @DisplayName("Quay lại Admin Dashboard từ trang Quản lý Người dùng")
    void shouldNavigateBackToDashboard() {
        AdminUsersPage usersPage = loginAndOpenUsersPage();
        usersPage.goBackToDashboard();
        waitForUrlContains("/admin/dashboard");
        assertTrue(driver.getCurrentUrl().contains("/admin/dashboard"));
    }

    @Test
    @DisplayName("Chặn truy cập /#/admin/users và chuyển về /admin/login khi chưa đăng nhập Admin")
    void shouldRedirectToAdminLoginWhenUnauthenticatedAccessingUsers() {
        openHashRoute("/admin/users");

        waitForUrlContains("/admin/login");
        assertTrue(driver.getCurrentUrl().contains("/admin/login"),
                "Unauthenticated access to /admin/users should redirect to /admin/login");
    }

    @Test
    @DisplayName("Hiển thị tooltip thời hạn khóa và lý do khi rê chuột vào trạng thái Đang bị khóa")
    void shouldShowBlockedTooltipWhenHoveringBlockedStatus() {
        AdminUsersPage usersPage = loginAndOpenUsersPage();
        usersPage.selectStatus("BLOCKED");

        if (usersPage.hasBlockedUsers()) {
            String tooltipText = usersPage.hoverFirstBlockedBadgeAndGetTooltipText();
            assertTrue(tooltipText.contains("Thời hạn:"),
                    "Tooltip should display lock duration");
            assertTrue(tooltipText.contains("Lý do:"),
                    "Tooltip should display lock reason");
        }
    }

    @Test
    @Tag("mutating")
    @DisplayName("[Local/Test DB] Khóa tài khoản 7 ngày rồi mở khóa lại trên trang Quản lý Người dùng")
    void shouldLockAndUnlockTestUserWhenMutatingEnabled() {
        AdminUsersPage usersPage = loginAndOpenUsersPage();
        String targetHandle = System.getProperty("testLockUserHandle", "").trim();
        if (!targetHandle.isEmpty()) {
            usersPage.search(targetHandle);
        }
        usersPage.selectStatus("ACTIVE");
        assertTrue(usersPage.hasLockableUser(), "Need at least 1 active test user to run lock/unlock E2E");

        usersPage.lockFirstActiveUser("7 Ngày", "E2E auto lock test");
        try {
            usersPage.selectStatus("BLOCKED");
            assertTrue(usersPage.hasBlockedUsers(), "User should appear under BLOCKED filter after locking");
        } finally {
            usersPage.selectStatus("BLOCKED");
            if (usersPage.hasBlockedUsers()) {
                usersPage.unlockFirstBlockedUser();
            }
        }

        usersPage.selectStatus("ACTIVE");
        assertTrue(usersPage.hasUsers(), "User should return to ACTIVE status after unlocking");
    }
}
