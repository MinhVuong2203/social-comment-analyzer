package com.social.e2e.tests;

import com.social.e2e.base.BaseUiTest;
import com.social.e2e.pages.AdminLoginPage;
import com.social.e2e.pages.AdminUsersPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        return usersPage;
    }

    @Test
    @DisplayName("Đăng nhập Admin và hiển thị trang Quản lý Người dùng")
    void shouldLoadAdminUsersPageAfterLogin() {
        loginAndOpenUsersPage();
    }

    @Test
    @DisplayName("Tìm kiếm và lọc người dùng theo trạng thái & gói VIP")
    void shouldFilterAndSearchUsers() {
        AdminUsersPage usersPage = loginAndOpenUsersPage();

        usersPage.search("van hung");
        assertEquals("van hung", usersPage.getSearchValue());

        usersPage.selectStatus("ACTIVE");
        usersPage.selectVipFilter("VIP");
        usersPage.selectStatus("ALL");
        usersPage.selectVipFilter("ALL");
        assertTrue(usersPage.isLoaded());
    }

    @Test
    @DisplayName("Quay lại Admin Dashboard từ trang Quản lý Người dùng")
    void shouldNavigateBackToDashboard() {
        AdminUsersPage usersPage = loginAndOpenUsersPage();
        usersPage.goBackToDashboard();
        waitForUrlContains("/admin/dashboard");
        assertTrue(driver.getCurrentUrl().contains("/admin/dashboard"));
    }
}
