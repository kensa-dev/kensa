package dev.kensa.playwright.junit

import com.microsoft.playwright.Browser
import com.microsoft.playwright.BrowserContext
import com.microsoft.playwright.BrowserType
import com.microsoft.playwright.Page
import com.microsoft.playwright.Playwright
import dev.kensa.playwright.PlaywrightBrowserDriver
import dev.kensa.uitesting.UserStub
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.mockStatic
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class KensaPlaywrightUiTestTest {

    class StubUser(driver: PlaywrightBrowserDriver) : UserStub<PlaywrightBrowserDriver>(driver)

    open class DefaultTest : KensaPlaywrightUiTest<StubUser>() {
        override fun createUser(driver: PlaywrightBrowserDriver) = StubUser(driver)
    }

    class ConfiguredTest(private val configure: (BrowserType.LaunchOptions) -> Unit) : DefaultTest() {
        override fun configureLaunchOptions(options: BrowserType.LaunchOptions) = configure(options)
    }

    class PageOptionsTest : DefaultTest() {
        override fun configurePageOptions(options: Browser.NewPageOptions) {
            options.setViewportSize(1280, 720).setLocale("fr-FR")
        }
    }

    class FirefoxTest(private val firefox: BrowserType) : DefaultTest() {
        override fun browserType(playwright: Playwright): BrowserType = firefox
    }

    private class Fixture {
        val context = mock<BrowserContext>()
        val page = mock<Page> { on { context() } doReturn context }
        val browser = mock<Browser> { on { newPage(any()) } doReturn page }
        val chromium = mock<BrowserType> { on { launch(any()) } doReturn browser }
        val playwright = mock<Playwright> { on { chromium() } doReturn chromium }

        init {
            whenever(context.browser()).thenReturn(browser)
        }

        fun <T> run(block: () -> T): T = mockStatic(Playwright::class.java).use {
            it.`when`<Playwright> { Playwright.create() }.thenReturn(playwright)
            block()
        }

        fun pageOptions(): Browser.NewPageOptions {
            val captor = ArgumentCaptor.forClass(Browser.NewPageOptions::class.java)
            verify(browser).newPage(captor.capture())
            return captor.value
        }

        fun launchOptions(): BrowserType.LaunchOptions {
            val captor = ArgumentCaptor.forClass(BrowserType.LaunchOptions::class.java)
            verify(chromium).launch(captor.capture())
            return captor.value
        }
    }

    @Test
    fun `createDriver launches headless chromium and opens a page on the browser`() {
        val f = Fixture()

        val driver = f.run { DefaultTest().createDriver() }

        f.launchOptions().headless shouldBe true
        verify(f.playwright).chromium()
        val options = f.pageOptions()
        options.viewportSize shouldBe null
        options.locale shouldBe null
        options.colorScheme shouldBe null
        verify(f.browser, never()).newContext(any())
        driver.page shouldBeSameInstanceAs f.page
    }

    @Test
    fun `configureLaunchOptions runs after the headless default so it can override it`() {
        val f = Fixture()

        f.run { ConfiguredTest { it.setHeadless(false) }.createDriver() }

        f.launchOptions().headless shouldBe false
    }

    @Test
    fun `createDriver closes playwright and rethrows the original exception when launch fails`() {
        val f = Fixture()
        val boom = RuntimeException("launch boom")
        whenever(f.chromium.launch(any())).doThrow(boom)

        val ex = shouldThrow<RuntimeException> { f.run { DefaultTest().createDriver() } }

        ex shouldBeSameInstanceAs boom
        verify(f.playwright).close()
    }

    @Test
    fun `the created driver closes the Playwright instance createDriver created`() {
        val f = Fixture()
        val driver = f.run { DefaultTest().createDriver() }

        driver.quit()

        verify(f.playwright).close()
    }

    @Test
    fun `browserType override selects the launched browser type`() {
        val f = Fixture()
        val firefox = mock<BrowserType> { on { launch(any()) } doReturn f.browser }

        f.run { FirefoxTest(firefox).createDriver() }

        verify(firefox).launch(any())
        verify(f.playwright, never()).chromium()
    }

    @Test
    fun `configurePageOptions override is applied to the options passed to newPage`() {
        val f = Fixture()

        f.run { PageOptionsTest().createDriver() }

        val options = f.pageOptions()
        options.viewportSize!!.get().width shouldBe 1280
        options.viewportSize!!.get().height shouldBe 720
        options.locale shouldBe "fr-FR"
    }
}
