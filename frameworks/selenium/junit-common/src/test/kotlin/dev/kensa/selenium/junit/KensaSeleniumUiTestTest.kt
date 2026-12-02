package dev.kensa.selenium.junit

import dev.kensa.selenium.SeleniumBrowserDriver
import dev.kensa.uitesting.UserStub
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mockConstruction
import org.mockito.kotlin.mock
import org.openqa.selenium.chrome.ChromeDriver
import org.openqa.selenium.chrome.ChromeDriverService
import org.openqa.selenium.chrome.ChromeOptions
import org.openqa.selenium.remote.RemoteWebDriver
import java.net.URL

class KensaSeleniumUiTestTest {

    private class StubUser(driver: SeleniumBrowserDriver) : UserStub<SeleniumBrowserDriver>(driver)

    private class DefaultTest : KensaSeleniumUiTest<StubUser>() {
        override fun createUser(driver: SeleniumBrowserDriver) = StubUser(driver)
    }

    private class CustomisedTest : KensaSeleniumUiTest<StubUser>() {
        override fun createUser(driver: SeleniumBrowserDriver) = StubUser(driver)
        override fun configureChromeOptions(options: ChromeOptions) {
            options.addArguments("--window-size=1920,1080")
        }
    }

    private class HeadedTest : KensaSeleniumUiTest<StubUser>() {
        override fun createUser(driver: SeleniumBrowserDriver) = StubUser(driver)
        override fun headless() = false
        override fun configureChromeOptions(options: ChromeOptions) {
            options.addArguments("--window-size=1920,1080")
        }
    }

    private class RemoteTest(private val url: URL, private val service: () -> ChromeDriverService? = { null }) : KensaSeleniumUiTest<StubUser>() {
        override fun createUser(driver: SeleniumBrowserDriver) = StubUser(driver)
        override fun remoteUrl(): URL = url
        override fun chromeDriverService(): ChromeDriverService? = service()
        override fun configureChromeOptions(options: ChromeOptions) {
            options.addArguments("--window-size=1920,1080")
        }
    }

    private class ServiceTest(private val service: ChromeDriverService) : KensaSeleniumUiTest<StubUser>() {
        override fun createUser(driver: SeleniumBrowserDriver) = StubUser(driver)
        override fun chromeDriverService(): ChromeDriverService = service
    }

    @Suppress("UNCHECKED_CAST")
    private fun ChromeOptions.args(): List<String> =
        (asMap()["goog:chromeOptions"] as Map<String, Any>)["args"] as List<String>

    @Test
    fun `default createDriver constructs one headless ChromeDriver and wraps it`() {
        val arguments = mutableListOf<List<Any?>>()
        mockConstruction(ChromeDriver::class.java) { _, context -> arguments += context.arguments() }.use { construction ->
            val driver = DefaultTest().createDriver()

            driver.webDriver shouldBeSameInstanceAs construction.constructed().single()
            (arguments.single().single() as ChromeOptions).args() shouldContainExactly
                listOf("--headless=new", "--no-sandbox", "--disable-dev-shm-usage")
        }
    }

    @Test
    fun `configureChromeOptions runs after the defaults`() {
        val arguments = mutableListOf<List<Any?>>()
        mockConstruction(ChromeDriver::class.java) { _, context -> arguments += context.arguments() }.use {
            CustomisedTest().createDriver()

            (arguments.single().single() as ChromeOptions).args() shouldContainExactly
                listOf("--headless=new", "--no-sandbox", "--disable-dev-shm-usage", "--window-size=1920,1080")
        }
    }

    @Test
    fun `headless false omits only the headless argument`() {
        val arguments = mutableListOf<List<Any?>>()
        mockConstruction(ChromeDriver::class.java) { _, context -> arguments += context.arguments() }.use {
            HeadedTest().createDriver()

            (arguments.single().single() as ChromeOptions).args() shouldContainExactly
                listOf("--no-sandbox", "--disable-dev-shm-usage", "--window-size=1920,1080")
        }
    }

    @Test
    fun `remoteUrl constructs one RemoteWebDriver with the url and options and no ChromeDriver`() {
        val url = URL("http://grid.example:4444/wd/hub")
        val remoteArguments = mutableListOf<List<Any?>>()
        mockConstruction(ChromeDriver::class.java).use { chrome ->
            mockConstruction(RemoteWebDriver::class.java) { _, context -> remoteArguments += context.arguments() }.use { remote ->
                val driver = RemoteTest(url).createDriver()

                chrome.constructed().size shouldBe 0
                driver.webDriver shouldBeSameInstanceAs remote.constructed().single()
                remoteArguments.single()[0] shouldBe url
                (remoteArguments.single()[1] as ChromeOptions).args() shouldContainExactly
                    listOf("--headless=new", "--no-sandbox", "--disable-dev-shm-usage", "--window-size=1920,1080")
            }
        }
    }

    @Test
    fun `remoteUrl takes precedence and chromeDriverService is never invoked`() {
        val url = URL("http://grid.example:4444/wd/hub")
        var serviceCalls = 0
        mockConstruction(ChromeDriver::class.java).use { chrome ->
            mockConstruction(RemoteWebDriver::class.java).use { remote ->
                RemoteTest(url) { serviceCalls++; mock<ChromeDriverService>() }.createDriver()

                chrome.constructed().size shouldBe 0
                remote.constructed().size shouldBe 1
                serviceCalls shouldBe 0
            }
        }
    }

    @Test
    fun `chromeDriverService constructs ChromeDriver with the service and options`() {
        val service = mock<ChromeDriverService>()
        val arguments = mutableListOf<List<Any?>>()
        mockConstruction(ChromeDriver::class.java) { _, context -> arguments += context.arguments() }.use { construction ->
            val driver = ServiceTest(service).createDriver()

            driver.webDriver shouldBeSameInstanceAs construction.constructed().single()
            arguments.single()[0] shouldBeSameInstanceAs service
            (arguments.single()[1] as ChromeOptions).args() shouldContainExactly
                listOf("--headless=new", "--no-sandbox", "--disable-dev-shm-usage")
        }
    }
}
