package dev.kensa.selenium

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.openqa.selenium.OutputType
import org.openqa.selenium.TakesScreenshot
import org.openqa.selenium.WebDriver
import org.openqa.selenium.chromium.ChromiumDriver
import java.util.Base64

class SeleniumBrowserDriverTest {

    @Test
    fun `quit calls webDriver quit exactly once`() {
        val webDriver = mock<WebDriver>()

        SeleniumBrowserDriver(webDriver).quit()

        verify(webDriver, times(1)).quit()
    }

    @Test
    fun `chromium driver screenshot uses CDP captureScreenshot beyond viewport and decodes base64`() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        val webDriver = mock<ChromiumDriver>()
        whenever(webDriver.executeCdpCommand(any(), any()))
            .thenReturn(mapOf("data" to Base64.getEncoder().encodeToString(bytes)))

        val result = SeleniumBrowserDriver(webDriver).takeScreenshot()

        result shouldBe bytes
        verify(webDriver).executeCdpCommand(
            eq("Page.captureScreenshot"),
            eq(mapOf("format" to "png", "captureBeyondViewport" to true))
        )
    }

    @Test
    fun `a non-Chromium driver falls back to a viewport screenshot`() {
        val bytes = byteArrayOf(9, 8, 7)
        val webDriver = mock<WebDriver>(extraInterfaces = arrayOf(TakesScreenshot::class))
        whenever((webDriver as TakesScreenshot).getScreenshotAs(OutputType.BYTES)).thenReturn(bytes)

        SeleniumBrowserDriver(webDriver).takeScreenshot() shouldBe bytes
    }

    @Test
    fun `driver that is not TakesScreenshot fails with IllegalArgumentException`() {
        val webDriver = mock<WebDriver>()

        shouldThrow<IllegalArgumentException> { SeleniumBrowserDriver(webDriver).takeScreenshot() }
    }
}
