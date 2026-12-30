package example.kotest

import dev.kensa.StateCollector
import dev.kensa.kotest.KensaTest
import dev.kensa.kotest.WithKotest
import io.kotest.engine.concurrency.TestExecutionMode
import io.kotest.matchers.be
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

class PollingExample : KensaTest(), WithKotest {
    override fun testExecutionMode() = TestExecutionMode.Concurrent

    @Test
    fun first() = polls("first", 300.milliseconds)

    @Test
    fun second() = polls("second", 200.milliseconds)

    @Test
    fun third() = polls("third", 100.milliseconds)

    private fun polls(id: String, wait: Duration) {
        val readyAt = TimeSource.Monotonic.markNow() + wait
        val seen = mutableSetOf<String?>()
        whenever { outputs.put("who", id) }
        thenEventually(
            StateCollector {
                seen += outputs.get<String>("who")
                readyAt.hasPassedNow()
            },
            be(true)
        )
        and(StateCollector { seen }, be(setOf(id)))
    }
}
