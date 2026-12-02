package dev.kensa.playwright

import com.microsoft.playwright.Page
import com.microsoft.playwright.Playwright
import dev.kensa.uitesting.BrowserDriver

/**
 * [BrowserDriver] implementation backed by a Playwright [Page].
 *
 * [quit] closes what the driver was given, in order, attempting every one. The first failure is
 * rethrown and later ones are added to it as suppressed.
 *
 * Example, owning the whole stack:
 * ```kotlin
 * override fun createDriver(): BrowserDriver {
 *     val playwright = Playwright.create()
 *     val browser = playwright.chromium().launch(BrowserType.LaunchOptions().setHeadless(true))
 *     return PlaywrightBrowserDriver(browser.newPage(), playwright)
 * }
 * ```
 *
 * Example, owning only the page's context (the browser and Playwright are managed elsewhere):
 * ```kotlin
 * PlaywrightBrowserDriver(page, listOf(page.context()))
 * ```
 */
class PlaywrightBrowserDriver private constructor(
    val page: Page,
    private val closing: () -> List<AutoCloseable>,
) : BrowserDriver {

    /** Closes the context, then its browser, then [playwright] on [quit]. */
    constructor(page: Page, playwright: Playwright) : this(
        page,
        {
            val context = page.context()
            listOfNotNull(context, context.browser(), playwright)
        },
    )

    /** Closes exactly [closing], in the order given, on [quit]. */
    constructor(page: Page, closing: List<AutoCloseable>) : this(page, { closing })

    override fun takeScreenshot(): ByteArray =
        page.screenshot(Page.ScreenshotOptions().setFullPage(true))

    override fun quit() {
        var primary: Throwable? = null
        for (closeable in closing()) {
            try {
                closeable.close()
            } catch (t: Throwable) {
                if (primary == null) primary = t else primary.addSuppressed(t)
            }
        }
        primary?.let { throw it }
    }
}
