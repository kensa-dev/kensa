package dev.kensa.state

import dev.kensa.output.json.fakeTestContainer
import dev.kensa.output.json.fakeTestInvocation
import dev.kensa.output.json.fakeTestMethodContainer
import dev.kensa.parse.ParseError
import dev.kensa.parse.RenderError
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ReportErrorsTest {

    class OrderTest {
        fun placesOrder() = Unit
        fun refunds() = Unit
        fun cancels() = Unit
    }

    private val placesOrder = OrderTest::class.java.getDeclaredMethod("placesOrder")
    private val refunds = OrderTest::class.java.getDeclaredMethod("refunds")
    private val cancels = OrderTest::class.java.getDeclaredMethod("cancels")

    @Test
    fun `no summary when no method has errors`() {
        val container = fakeTestContainer(
            testClass = OrderTest::class.java,
            methodContainers = listOf(fakeTestMethodContainer(method = placesOrder, invocations = listOf(fakeTestInvocation()))),
        )

        ReportErrors.summaryOf(container).shouldBeNull()
    }

    @Test
    fun `lists each failing method with its parse and render errors`() {
        val container = fakeTestContainer(
            testClass = OrderTest::class.java,
            methodContainers = listOf(
                fakeTestMethodContainer(method = placesOrder, parseErrors = listOf(ParseError(42, "bad token")), invocations = listOf(fakeTestInvocation())),
                fakeTestMethodContainer(method = refunds, invocations = listOf(fakeTestInvocation(renderErrors = listOf(RenderError("ValueResolution", "no value"))))),
                fakeTestMethodContainer(method = cancels, invocations = listOf(fakeTestInvocation())),
            ),
        )

        ReportErrors.summaryOf(container) shouldBe
            "Kensa report has errors in 2 tests of OrderTest:\n" +
            "  placesOrder  line 42: bad token\n" +
            "  refunds  render error (ValueResolution): no value"
    }

    @Test
    fun `a single failing method reads as one test`() {
        val container = fakeTestContainer(
            testClass = OrderTest::class.java,
            methodContainers = listOf(fakeTestMethodContainer(method = refunds, parseErrors = listOf(ParseError(7, "oops")))),
        )

        ReportErrors.summaryOf(container) shouldBe "Kensa report has errors in 1 test of OrderTest:\n  refunds  line 7: oops"
    }

    @Test
    fun `a parse error without a line omits the line prefix`() {
        val container = fakeTestContainer(
            testClass = OrderTest::class.java,
            methodContainers = listOf(fakeTestMethodContainer(method = refunds, parseErrors = listOf(ParseError(-1, "unable")))),
        )

        ReportErrors.summaryOf(container) shouldBe "Kensa report has errors in 1 test of OrderTest:\n  refunds  unable"
    }

    @Test
    fun `the same render error across invocations is listed once`() {
        val error = RenderError("ParameterFixture", "boom")
        val container = fakeTestContainer(
            testClass = OrderTest::class.java,
            methodContainers = listOf(
                fakeTestMethodContainer(
                    method = refunds,
                    invocations = listOf(fakeTestInvocation(renderErrors = listOf(error)), fakeTestInvocation(renderErrors = listOf(error))),
                ),
            ),
        )

        ReportErrors.summaryOf(container) shouldBe "Kensa report has errors in 1 test of OrderTest:\n  refunds  render error (ParameterFixture): boom"
    }
}
