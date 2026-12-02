package dev.kensa.selenium.junit

import dev.kensa.selenium.SeleniumBrowserDriver
import dev.kensa.uitesting.UserStub
import dev.kensa.uitesting.junit.KensaUiTest
import org.openqa.selenium.chrome.ChromeDriver
import org.openqa.selenium.chrome.ChromeDriverService
import org.openqa.selenium.chrome.ChromeOptions
import org.openqa.selenium.remote.RemoteWebDriver
import java.net.URL

/**
 * Base class for Kensa UI tests that use Selenium. Handles driver creation —
 * subclasses only need to provide the [UserStub].
 *
 * Defaults: headless Chrome with `--headless=new`, `--no-sandbox`,
 * `--disable-dev-shm-usage` (CI-friendly). Override [configureChromeOptions] to customise,
 * [headless] to run headed, [remoteUrl] to use a grid, [chromeDriverService] to configure the
 * local driver service, or [createDriver] to supply your own driver.
 *
 * Example (Kotlin):
 * ```kotlin
 * class LoginTest : KensaSeleniumUiTest<TheUser>() {
 *     override fun createUser(driver: SeleniumBrowserDriver) = TheUser(driver)
 *
 *     override fun configureChromeOptions(options: ChromeOptions) {
 *         options.addArguments("--window-size=1920,1080")
 *     }
 * }
 * ```
 *
 * Example (Java):
 * ```java
 * public class LoginTest extends KensaSeleniumUiTest<TheUser> {
 *     @Override
 *     public TheUser createUser(SeleniumBrowserDriver driver) {
 *         return new TheUser(driver);
 *     }
 *
 *     @Override
 *     protected void configureChromeOptions(ChromeOptions options) {
 *         options.addArguments("--window-size=1920,1080");
 *     }
 * }
 * ```
 */
abstract class KensaSeleniumUiTest<U : UserStub<SeleniumBrowserDriver>> : KensaUiTest<SeleniumBrowserDriver, U>() {

    /** Customise the [ChromeOptions] before the browser is launched. Default: no-op. */
    protected open fun configureChromeOptions(options: ChromeOptions) {}

    /** Whether to pass `--headless=new`. Default: `true`. */
    protected open fun headless(): Boolean = true

    /**
     * URL of a remote WebDriver endpoint such as a grid. When non-null a [RemoteWebDriver] is used.
     * A [RemoteWebDriver] is not a `ChromiumDriver`, so screenshots are viewport-only rather than full-page.
     * Default: `null`.
     */
    protected open fun remoteUrl(): URL? = null

    /**
     * The [ChromeDriverService] for a local [ChromeDriver]. Not called when [remoteUrl] is set.
     * Called once per test; the driver stops the service when it quits. Default: `null`.
     */
    protected open fun chromeDriverService(): ChromeDriverService? = null

    /**
     * Creates the browser driver. Anything you create yourself and do not hand to the driver is yours to close.
     */
    override fun createDriver(): SeleniumBrowserDriver {
        val options = ChromeOptions().apply {
            if (headless()) addArguments("--headless=new")
            addArguments("--no-sandbox", "--disable-dev-shm-usage")
        }
        configureChromeOptions(options)
        val webDriver = remoteUrl()?.let { RemoteWebDriver(it, options) }
            ?: chromeDriverService()?.let { ChromeDriver(it, options) }
            ?: ChromeDriver(options)
        return SeleniumBrowserDriver(webDriver)
    }
}
