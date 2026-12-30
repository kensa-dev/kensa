package dev.kensa.kotest

import dev.kensa.Kensa
import example.kotest.IsolatedExample
import example.kotest.IsolatedWithReportError
import example.kotest.PollingExample
import example.kotest.ThreadChangingExample
import example.kotest.Unrenderable
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceAccessMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock(value = Resources.SYSTEM_PROPERTIES, mode = ResourceAccessMode.READ_WRITE)
class KotestListenerTest {

    private val property = "kensa.fail.on.report.errors"

    @AfterEach
    fun clear() {
        System.clearProperty(property)
    }

    @Test
    fun `instance per root reports every test in the class report`() {
        val report = runSpecs("isolated-annotation", IsolatedExample::class).shouldHavePassed().report(IsolatedExample::class)

        report.getString("state", null) shouldBe "Passed"
        report.objects("tests").map { it.getString("testMethod", null) to it.objects("invocations").size } shouldContainExactlyInAnyOrder
            listOf("first" to 1, "second" to 1)
    }

    @Test
    fun `instance per root fails the spec on report errors once`() {
        System.setProperty(property, "true")
        Kensa.konfigure { renderers.addValueRenderer(Unrenderable::class.java) { throw IllegalStateException("cannot render") } }

        val result = runSpecs("isolated-report-errors", IsolatedWithReportError::class).results

        result.testEvents().succeeded().count() shouldBe 2L
        result.containerEvents().failed().count() shouldBe 1L
    }

    @Test
    fun `a test that starts while another is polling leaves its context alone`() {
        val report = runSpecs("polling-annotation", PollingExample::class).shouldHavePassed().report(PollingExample::class)

        listOf("first" to "First", "second" to "Second", "third" to "Third").forEach { (id, displayName) ->
            report.test(displayName).invocation().named("capturedOutputs") shouldBe mapOf("who" to id)
        }
    }

    @Test
    fun `a suspending test keeps its Kensa context when it changes thread`() {
        val report = runSpecs("changes-thread", ThreadChangingExample::class).shouldHavePassed().report(ThreadChangingExample::class)

        report.test("Changes Thread").invocation().named("capturedOutputs") shouldBe mapOf("after" to "resumed")
    }
}
