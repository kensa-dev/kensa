package dev.kensa.kotest

import dev.kensa.StateCollector
import dev.kensa.context.TestContext
import dev.kensa.context.TestContextHolder
import dev.kensa.fixture.Fixtures
import dev.kensa.outputs.CapturedOutputs
import dev.kensa.state.CapturedInteractions
import dev.kensa.state.SetupStrategy
import io.kotest.matchers.Matcher
import io.kotest.matchers.be
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class KotestPollingThreadContextTest {

    private val testContext = newTestContext()
    private val harness = Harness()

    @BeforeEach
    fun setUp() = TestContextHolder.bindToCurrentThread(testContext)

    @AfterEach
    fun tearDown() = TestContextHolder.clearFromThread()

    @Test
    fun `thenEventually with a matcher`() = assertContextSurvivesPolling { collector ->
        thenEventually(collector, be(true))
    }

    @Test
    fun `thenEventually with a block`() = assertContextSurvivesPolling { collector ->
        thenEventually(2.seconds, collector) { check(this) }
    }

    @Test
    fun `thenEventually with a spec`() = assertContextSurvivesPolling { collector ->
        thenEventually(object : ThenSpec<Boolean> {
            override val collector = collector
            override val matcher = be(true)
        })
    }

    @Test
    fun `thenContinually with a matcher`() = assertContextSurvivesPolling { collector ->
        thenContinually(100.milliseconds, collector, Matcher.always())
    }

    @Test
    fun `thenContinually with a block`() = assertContextSurvivesPolling { collector ->
        thenContinually(100.milliseconds, collector) { }
    }

    private fun assertContextSurvivesPolling(check: WithKotest.(StateCollector<Boolean>) -> Unit) {
        val seen = mutableListOf<TestContext?>()
        val collector = StateCollector {
            seen += TestContextHolder.testContextOrNull()
            TestContextHolder.bindToCurrentThread(newTestContext())
            seen.size > 1
        }

        harness.check(collector)

        seen.distinct() shouldBe listOf(testContext)
    }

    private fun Matcher.Companion.always() = Matcher<Boolean> { io.kotest.matchers.MatcherResult(true, { "" }, { "" }) }

    private fun newTestContext() = TestContext(CapturedInteractions(SetupStrategy.Ignored), Fixtures(), CapturedOutputs())

    class Harness : WithKotest
}
