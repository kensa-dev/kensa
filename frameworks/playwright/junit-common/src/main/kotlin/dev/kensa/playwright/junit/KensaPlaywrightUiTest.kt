package dev.kensa.playwright.junit

import com.microsoft.playwright.Browser
import com.microsoft.playwright.BrowserType
import com.microsoft.playwright.Playwright
import dev.kensa.playwright.PlaywrightBrowserDriver
import dev.kensa.uitesting.UserStub
import dev.kensa.uitesting.junit.KensaUiTest

/**
 * Base class for Kensa UI tests that use Playwright. Handles driver creation —
 * subclasses only need to provide the [UserStub].
 *
 * Defaults: headless Chromium. Override [configureLaunchOptions], [browserType] and
 * [configurePageOptions] to customise, or [createDriver] to supply your own driver.
 *
 * Example (Kotlin):
 * ```kotlin
 * class LoginTest : KensaPlaywrightUiTest<TheUser>() {
 *     override fun createUser(driver: PlaywrightBrowserDriver) = TheUser(driver)
 *
 *     override fun configureLaunchOptions(options: BrowserType.LaunchOptions) {
 *         options.setHeadless(false).setSlowMo(100.0)
 *     }
 * }
 * ```
 *
 * Example (Java):
 * ```java
 * public class LoginTest extends KensaPlaywrightUiTest<TheUser> {
 *     @Override
 *     public TheUser createUser(PlaywrightBrowserDriver driver) {
 *         return new TheUser(driver);
 *     }
 *
 *     @Override
 *     protected void configureLaunchOptions(BrowserType.LaunchOptions options) {
 *         options.setHeadless(false);
 *     }
 * }
 * ```
 */
abstract class KensaPlaywrightUiTest<U : UserStub<PlaywrightBrowserDriver>> : KensaUiTest<PlaywrightBrowserDriver, U>() {

    /** Customise the [BrowserType.LaunchOptions] before the browser is launched. Default: no-op. */
    protected open fun configureLaunchOptions(options: BrowserType.LaunchOptions) {}

    /** The [BrowserType] to launch. Default: Chromium. */
    protected open fun browserType(playwright: Playwright): BrowserType = playwright.chromium()

    /** Customise the [Browser.NewPageOptions] used to open the page. Default: no-op. */
    protected open fun configurePageOptions(options: Browser.NewPageOptions) {}

    /**
     * Launches the browser and opens a page. The returned driver closes the context, browser and
     * Playwright on quit. Anything you create yourself and do not hand to the driver is yours to close.
     */
    override fun createDriver(): PlaywrightBrowserDriver {
        val playwright = Playwright.create()
        try {
            val launchOptions = BrowserType.LaunchOptions().setHeadless(true)
            configureLaunchOptions(launchOptions)
            val browser = browserType(playwright).launch(launchOptions)
            val pageOptions = Browser.NewPageOptions()
            configurePageOptions(pageOptions)
            return PlaywrightBrowserDriver(browser.newPage(pageOptions), playwright)
        } catch (t: Throwable) {
            runCatching { playwright.close() }
            throw t
        }
    }
}
