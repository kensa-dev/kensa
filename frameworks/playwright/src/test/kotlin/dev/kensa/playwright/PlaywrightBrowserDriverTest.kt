package dev.kensa.playwright

import com.microsoft.playwright.Browser
import com.microsoft.playwright.BrowserContext
import com.microsoft.playwright.Page
import com.microsoft.playwright.Playwright
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class PlaywrightBrowserDriverTest {

    @Nested
    inner class PlaywrightConstructor {

        @Test
        fun `quit closes browser and playwright then propagates the original exception when context_close throws`() {
            val playwright = mock<Playwright>()
            val browser = mock<Browser>()
            val context = mock<BrowserContext> {
                on { browser() } doReturn browser
            }
            val page = mock<Page> {
                on { context() } doReturn context
            }
            whenever(context.close()).doThrow(RuntimeException("context boom"))

            val ex = shouldThrow<RuntimeException> { PlaywrightBrowserDriver(page, playwright).quit() }

            ex.message shouldBe "context boom"
            verify(browser).close()
            verify(playwright).close()
        }

        @Test
        fun `quit closes playwright then propagates the original exception when browser_close throws`() {
            val playwright = mock<Playwright>()
            val browser = mock<Browser>()
            val context = mock<BrowserContext> {
                on { browser() } doReturn browser
            }
            val page = mock<Page> {
                on { context() } doReturn context
            }
            whenever(browser.close()).doThrow(RuntimeException("browser boom"))

            val ex = shouldThrow<RuntimeException> { PlaywrightBrowserDriver(page, playwright).quit() }

            ex.message shouldBe "browser boom"
            verify(playwright).close()
        }

        @Test
        fun `quit attaches subsequent failure as suppressed when both context_close and browser_close throw`() {
            val playwright = mock<Playwright>()
            val browser = mock<Browser>()
            val context = mock<BrowserContext> {
                on { browser() } doReturn browser
            }
            val page = mock<Page> {
                on { context() } doReturn context
            }
            whenever(context.close()).doThrow(RuntimeException("context boom"))
            whenever(browser.close()).doThrow(RuntimeException("browser boom"))

            val ex = shouldThrow<RuntimeException> { PlaywrightBrowserDriver(page, playwright).quit() }

            ex.message shouldBe "context boom"
            ex.suppressed.map { it.message } shouldBe listOf("browser boom")
            verify(playwright).close()
        }

        @Test
        fun `quit closes context then browser then playwright`() {
            val playwright = mock<Playwright>()
            val browser = mock<Browser>()
            val context = mock<BrowserContext> {
                on { browser() } doReturn browser
            }
            val page = mock<Page> {
                on { context() } doReturn context
            }

            PlaywrightBrowserDriver(page = page, playwright = playwright).quit()

            inOrder(context, browser, playwright) {
                verify(context).close()
                verify(browser).close()
                verify(playwright).close()
            }
        }

        @Test
        fun `quit closes context and playwright without error when the context has no browser`() {
            val playwright = mock<Playwright>()
            val context = mock<BrowserContext> {
                on { browser() } doReturn null
            }
            val page = mock<Page> {
                on { context() } doReturn context
            }

            PlaywrightBrowserDriver(page, playwright).quit()

            inOrder(context, playwright) {
                verify(context).close()
                verify(playwright).close()
            }
        }
    }

    @Nested
    inner class ClosingListConstructor {

        @Test
        fun `closes the given closeables in order`() {
            val page = mock<Page>()
            val first = mock<AutoCloseable>()
            val second = mock<AutoCloseable>()
            val third = mock<AutoCloseable>()

            PlaywrightBrowserDriver(page, listOf(first, second, third)).quit()

            inOrder(first, second, third) {
                verify(first).close()
                verify(second).close()
                verify(third).close()
            }
        }

        @Test
        fun `attempts every close, rethrows the first failure and suppresses later ones`() {
            val page = mock<Page>()
            val first = mock<AutoCloseable> { on { close() } doThrow RuntimeException("first boom") }
            val second = mock<AutoCloseable>()
            val third = mock<AutoCloseable> { on { close() } doThrow RuntimeException("third boom") }

            val ex = shouldThrow<RuntimeException> { PlaywrightBrowserDriver(page, listOf(first, second, third)).quit() }

            ex.message shouldBe "first boom"
            ex.suppressed.map { it.message } shouldBe listOf("third boom")
            verify(second).close()
        }

        @Test
        fun `with no closeables quits without touching the page`() {
            val page = mock<Page>()

            PlaywrightBrowserDriver(page, emptyList()).quit()

            verifyNoInteractions(page)
        }
    }
}
