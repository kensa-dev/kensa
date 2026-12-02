package dev.kensa.selenium.junit;

import dev.kensa.selenium.SeleniumBrowserDriver;
import dev.kensa.uitesting.UserStub;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.remote.RemoteWebDriver;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class JavaCallerCompatibilityTest {

    static class JavaUser extends UserStub<SeleniumBrowserDriver> {
        JavaUser(SeleniumBrowserDriver driver) {
            super(driver);
        }
    }

    static class JavaUiTest extends KensaSeleniumUiTest<JavaUser> {
        @Override
        public JavaUser createUser(SeleniumBrowserDriver driver) {
            return new JavaUser(driver);
        }

        @Override
        protected void configureChromeOptions(ChromeOptions options) {
            options.addArguments("--window-size=1920,1080");
        }
    }

    static class JavaRemoteUiTest extends JavaUiTest {
        static final URL GRID = url();

        private static URL url() {
            try {
                return new URL("http://grid.example:4444/wd/hub");
            } catch (MalformedURLException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        protected boolean headless() {
            return false;
        }

        @Override
        protected URL remoteUrl() {
            return GRID;
        }
    }

    static class JavaOwnDriverUiTest extends JavaUiTest {
        final SeleniumBrowserDriver driver = new SeleniumBrowserDriver(mock(WebDriver.class));

        @Override
        public SeleniumBrowserDriver createDriver() {
            return driver;
        }
    }

    @Test
    void javaOverrideOfCreateDriverSuppliesTheDriver() {
        JavaOwnDriverUiTest test = new JavaOwnDriverUiTest();

        assertSame(test.driver, test.createDriver());
    }

    @Test
    @SuppressWarnings("unchecked")
    void javaOverridesOfHeadlessAndRemoteUrlAreHonouredByCreateDriver() {
        List<Object> arguments = new ArrayList<>();

        try (MockedConstruction<RemoteWebDriver> ignored =
                     Mockito.mockConstruction(RemoteWebDriver.class, (mock, context) -> arguments.addAll(context.arguments()))) {
            new JavaRemoteUiTest().createDriver();
        }

        assertEquals(JavaRemoteUiTest.GRID, arguments.get(0));
        ChromeOptions options = (ChromeOptions) arguments.get(1);
        Map<String, Object> chromeOptions = (Map<String, Object>) options.asMap().get("goog:chromeOptions");
        List<String> args = (List<String>) chromeOptions.get("args");
        assertFalse(args.contains("--headless=new"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void javaOverrideOfConfigureChromeOptionsIsHonouredByCreateDriver() {
        List<Object> arguments = new ArrayList<>();

        try (MockedConstruction<ChromeDriver> ignored =
                     Mockito.mockConstruction(ChromeDriver.class, (mock, context) -> arguments.addAll(context.arguments()))) {
            new JavaUiTest().createDriver();
        }

        ChromeOptions options = (ChromeOptions) arguments.get(0);
        Map<String, Object> chromeOptions = (Map<String, Object>) options.asMap().get("goog:chromeOptions");
        List<String> args = (List<String>) chromeOptions.get("args");
        assertEquals("--window-size=1920,1080", args.get(args.size() - 1));
    }

    @Test
    void quitOnJavaConstructedDriverQuitsTheWebDriver() {
        WebDriver webDriver = mock(WebDriver.class);

        new SeleniumBrowserDriver(webDriver).quit();

        verify(webDriver).quit();
    }
}
