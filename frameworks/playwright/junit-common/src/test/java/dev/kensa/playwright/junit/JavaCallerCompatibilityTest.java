package dev.kensa.playwright.junit;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import dev.kensa.playwright.PlaywrightBrowserDriver;
import dev.kensa.uitesting.UserStub;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JavaCallerCompatibilityTest {

    static class JavaUser extends UserStub<PlaywrightBrowserDriver> {
        JavaUser(PlaywrightBrowserDriver driver) {
            super(driver);
        }
    }

    static class JavaUiTest extends KensaPlaywrightUiTest<JavaUser> {
        @Override
        public JavaUser createUser(PlaywrightBrowserDriver driver) {
            return new JavaUser(driver);
        }

        @Override
        protected void configureLaunchOptions(BrowserType.LaunchOptions options) {
            options.setHeadless(false);
        }
    }

    static class JavaConfiguredUiTest extends JavaUiTest {
        @Override
        protected BrowserType browserType(Playwright playwright) {
            return playwright.firefox();
        }

        @Override
        protected void configurePageOptions(Browser.NewPageOptions options) {
            options.setLocale("fr-FR");
        }
    }

    static class JavaOwnDriverUiTest extends JavaUiTest {
        final PlaywrightBrowserDriver driver = new PlaywrightBrowserDriver(mock(Page.class), List.of());

        @Override
        public PlaywrightBrowserDriver createDriver() {
            return driver;
        }
    }

    @Test
    void javaOverrideOfCreateDriverSuppliesTheDriver() {
        JavaOwnDriverUiTest test = new JavaOwnDriverUiTest();

        assertSame(test.driver, test.createDriver());
    }

    @Test
    void javaOverridesOfBrowserTypeAndConfigurePageOptionsAreHonouredByCreateDriver() {
        Page page = mock(Page.class);
        Browser browser = mock(Browser.class);
        when(browser.newPage(any())).thenReturn(page);
        BrowserType firefox = mock(BrowserType.class);
        when(firefox.launch(any())).thenReturn(browser);
        Playwright playwright = mock(Playwright.class);
        when(playwright.firefox()).thenReturn(firefox);

        try (MockedStatic<Playwright> playwrightStatic = Mockito.mockStatic(Playwright.class)) {
            playwrightStatic.when(Playwright::create).thenReturn(playwright);

            new JavaConfiguredUiTest().createDriver();
        }

        ArgumentCaptor<Browser.NewPageOptions> captor = ArgumentCaptor.forClass(Browser.NewPageOptions.class);
        verify(browser).newPage(captor.capture());
        assertEquals("fr-FR", captor.getValue().locale);
        verify(playwright, never()).chromium();
    }

    @Test
    void javaOverrideOfConfigureLaunchOptionsIsHonouredByCreateDriver() {
        Page page = mock(Page.class);
        Browser browser = mock(Browser.class);
        when(browser.newPage(any())).thenReturn(page);
        BrowserType chromium = mock(BrowserType.class);
        when(chromium.launch(any())).thenReturn(browser);
        Playwright playwright = mock(Playwright.class);
        when(playwright.chromium()).thenReturn(chromium);

        try (MockedStatic<Playwright> playwrightStatic = Mockito.mockStatic(Playwright.class)) {
            playwrightStatic.when(Playwright::create).thenReturn(playwright);

            new JavaUiTest().createDriver();
        }

        ArgumentCaptor<BrowserType.LaunchOptions> captor = ArgumentCaptor.forClass(BrowserType.LaunchOptions.class);
        verify(chromium).launch(captor.capture());
        assertFalse(captor.getValue().headless);
    }

    @Test
    void quitOnJavaConstructedDriverClosesPlaywright() {
        Browser browser = mock(Browser.class);
        BrowserContext context = mock(BrowserContext.class);
        when(context.browser()).thenReturn(browser);
        Page page = mock(Page.class);
        when(page.context()).thenReturn(context);
        Playwright playwright = mock(Playwright.class);

        new PlaywrightBrowserDriver(page, playwright).quit();

        verify(playwright).close();
    }
}
