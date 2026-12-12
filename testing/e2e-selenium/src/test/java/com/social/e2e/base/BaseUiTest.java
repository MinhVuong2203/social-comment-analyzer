package com.social.e2e.base;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.openqa.selenium.By;
import org.openqa.selenium.Cookie;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;

/**
 * Base class for all Selenium UI/E2E tests.
 * Supports:
 * - -DbaseUrl (default: http://localhost:5173)
 * - -Dheadless (default: false; ignored when attaching via debuggerAddress)
 * - -DdebuggerAddress (e.g. 127.0.0.1:9222) to attach to an already-open Chrome session
 * - -DchromeUserDataDir / -DchromeProfile (optional local Chrome profile)
 * - -DapiUrl + -DsessionCookie (optional JSESSIONID injection for Backend domain)
 */
public abstract class BaseUiTest {

    protected WebDriver driver;
    protected WebDriverWait wait;
    protected String baseUrl;

    private boolean attachedToExistingChrome;
    private boolean authenticatedSession;

    @BeforeEach
    void setUp() {
        baseUrl = System.getProperty("baseUrl", "http://localhost:5173").replaceAll("/+$", "");
        boolean headless = Boolean.parseBoolean(System.getProperty("headless", "false"));
        String debuggerAddress = System.getProperty("debuggerAddress", "").trim();
        String chromeUserDataDir = System.getProperty("chromeUserDataDir", "").trim();
        String chromeProfile = System.getProperty("chromeProfile", "Default").trim();
        String apiUrl = System.getProperty("apiUrl", "").trim().replaceAll("/+$", "");
        String sessionCookie = System.getProperty("sessionCookie", "").trim();

        ChromeOptions options = new ChromeOptions();

        if (!debuggerAddress.isEmpty()) {
            options.setExperimentalOption("debuggerAddress", debuggerAddress);
            attachedToExistingChrome = true;
            authenticatedSession = true;
        } else {
            if (!chromeUserDataDir.isEmpty()) {
                options.addArguments("--user-data-dir=" + chromeUserDataDir);
                options.addArguments("--profile-directory=" + chromeProfile);
                authenticatedSession = true;
            }
            if (headless) {
                options.addArguments("--headless=new");
            }
            options.addArguments("--window-size=1440,900");
            options.addArguments("--disable-gpu");
            options.addArguments("--no-sandbox");
        }

        driver = new ChromeDriver(options);
        wait = new WebDriverWait(driver, Duration.ofSeconds(12));

        if (!apiUrl.isEmpty() && !sessionCookie.isEmpty()) {
            driver.get(apiUrl + "/api/health");
            driver.manage().addCookie(new Cookie("JSESSIONID", sessionCookie));
            authenticatedSession = true;
        }
    }

    @AfterEach
    void tearDown() {
        if (driver != null && !attachedToExistingChrome) {
            driver.quit();
        }
    }

    protected boolean isAuthenticatedSession() {
        return authenticatedSession;
    }

    protected void openHashRoute(String hashRoute) {
        String normalized = hashRoute.startsWith("/") ? hashRoute : "/" + hashRoute;
        driver.get(baseUrl + "/#" + normalized);
    }

    protected WebElement waitVisible(By locator) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(locator));
    }

    protected WebElement waitClickable(By locator) {
        return wait.until(ExpectedConditions.elementToBeClickable(locator));
    }

    protected void waitForUrlContains(String fragment) {
        wait.until(ExpectedConditions.urlContains(fragment));
    }
}
