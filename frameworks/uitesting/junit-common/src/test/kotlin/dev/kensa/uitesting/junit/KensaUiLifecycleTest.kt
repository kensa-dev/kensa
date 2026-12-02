package dev.kensa.uitesting.junit

import dev.kensa.Kensa
import dev.kensa.uitesting.SCREENSHOTS_KEY
import dev.kensa.uitesting.uiTesting
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Isolated
import org.junit.platform.engine.discovery.DiscoverySelectors.selectClass
import org.junit.platform.testkit.engine.EngineExecutionResults
import org.junit.platform.testkit.engine.EngineTestKit

@Isolated
class KensaUiLifecycleTest {

    private var outputEnabled = true
    private var autoScreenshotOnFailure = false

    @BeforeEach
    fun disableOutput() {
        Kensa.konfigure {
            outputEnabled = isOutputEnabled
            autoScreenshotOnFailure = uiTesting.autoScreenshotOnFailure
            isOutputEnabled = false
        }
        Events.reset()
    }

    @AfterEach
    fun restoreConfiguration() {
        Kensa.konfigure {
            isOutputEnabled = outputEnabled
            uiTesting.autoScreenshotOnFailure = autoScreenshotOnFailure
        }
        Events.reset()
    }

    private fun run(fixture: Class<*>): EngineExecutionResults =
        EngineTestKit.engine("junit-jupiter")
            .configurationParameter("junit.jupiter.execution.parallel.enabled", "false")
            .selectors(selectClass(fixture))
            .execute()

    private fun capturedScreenshots() = Events.contexts.single().attachments.getOrNull(SCREENSHOTS_KEY).shouldNotBeNull().all()

    @Nested
    inner class DriverLifecycle {

        @Test
        fun `each test creates its driver and user before running and quits the driver once afterwards`() {
            run(TwoTestsFixture::class.java).testEvents().assertStatistics { it.started(2).succeeded(2).failed(0) }

            Events.log shouldHaveSize 8
            Events.log.chunked(4).forEach { it shouldContainExactly listOf("createDriver", "createUser", "test", "quit") }
            Events.drivers.map { it.quitCount } shouldContainExactly listOf(1, 1)
        }

        @Test
        fun `a parameterised test gets one driver and one quit per invocation`() {
            run(ParameterisedFixture::class.java).testEvents().assertStatistics { it.started(3).succeeded(3).failed(0) }

            Events.drivers shouldHaveSize 3
            Events.drivers.map { it.quitCount } shouldContainExactly listOf(1, 1, 1)
            Events.log.count { it == "createDriver" } shouldBe 3
            Events.log.count { it == "quit" } shouldBe 3
            Events.log.filter { it.startsWith("test:") } shouldContainExactly listOf("test:1", "test:2", "test:3")
        }

        @Test
        fun `a quit that throws does not fail the test`() {
            run(ThrowingQuitFixture::class.java).testEvents().assertStatistics { it.started(1).succeeded(1).failed(0) }

            Events.drivers.single().quitCount shouldBe 1
        }

        @Test
        fun `BeforeEach methods run after the driver and user are installed`() {
            run(BeforeEachFixture::class.java).testEvents().assertStatistics { it.succeeded(1).failed(0) }

            Events.log shouldContainExactly listOf("createDriver", "createUser", "beforeEach:userAvailable=FakeUser", "test", "quit")
        }
    }

    @Nested
    inner class Screenshots {

        @Test
        fun `explicit screenshots from a user action are attached to the test context in order`() {
            run(ExplicitScreenshotsFixture::class.java).testEvents().assertStatistics { it.succeeded(1) }

            val screenshots = capturedScreenshots()

            screenshots.map { it.label } shouldContainExactly listOf("first", "second")
            screenshots.map { it.format }.distinct() shouldContainExactly listOf("png")
            screenshots.first().bytes.toList() shouldContainExactly listOf<Byte>(1, 2, 3)
        }

        @Test
        fun `a failing test gets an onFailure screenshot when autoScreenshotOnFailure is true`() {
            Kensa.konfigure { uiTesting.autoScreenshotOnFailure = true }

            run(FailingFixture::class.java).testEvents().assertStatistics { it.started(1).failed(1) }

            capturedScreenshots().map { it.label } shouldContainExactly listOf("onFailure")
        }

        @Test
        fun `a failing test gets no onFailure screenshot when autoScreenshotOnFailure is false`() {
            Kensa.konfigure { uiTesting.autoScreenshotOnFailure = false }

            run(FailingFixture::class.java).testEvents().assertStatistics { it.started(1).failed(1) }

            capturedScreenshots() shouldHaveSize 0
        }
    }

    @Nested
    inner class UserExtension {

        @Test
        fun `a base extending KensaUiTest with a user extension on a KensaTest interface runs with constructor injection`() {
            run(AppUiFixture::class.java).testEvents().assertStatistics { it.started(2).succeeded(2).failed(0) }

            Events.appContexts shouldHaveSize 2
            Events.appContexts[0] shouldBeSameInstanceAs Events.appContexts[1]
        }

        @Test
        fun `the user extension beforeEach runs after the KensaUiExtension has installed the user`() {
            run(AppUiFixture::class.java).testEvents().assertStatistics { it.succeeded(2) }

            Events.log.take(6) shouldContainExactly listOf(
                "constructor",
                "createDriver",
                "createUser",
                "userExtension.beforeEach:userInstalled=true:testContextBound=true",
                "test",
                "quit",
            )
        }
    }
}
