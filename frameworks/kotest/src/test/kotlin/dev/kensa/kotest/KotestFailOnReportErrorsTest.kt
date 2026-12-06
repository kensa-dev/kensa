package dev.kensa.kotest

import dev.kensa.Kensa
import example.kotest.Unrenderable
import example.kotest.WithReportError
import example.kotest.WithoutReportError
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceAccessMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.engine.discovery.DiscoverySelectors
import org.junit.platform.testkit.engine.EngineTestKit
import java.nio.file.Paths
import kotlin.io.path.Path
import kotlin.reflect.KClass

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock(value = Resources.SYSTEM_PROPERTIES, mode = ResourceAccessMode.READ_WRITE)
class KotestFailOnReportErrorsTest {

    private val property = "kensa.fail.on.report.errors"

    @BeforeEach
    fun configure() {
        Kensa.konfigure {
            sourceLocations = listOf(Path("src/test/kotlin"))
            renderers.addValueRenderer(Unrenderable::class.java) { throw IllegalStateException("cannot render") }
            outputDir = Paths.get("build", "kotest-output")
        }
    }

    @AfterEach
    fun clear() {
        System.clearProperty(property)
    }

    private fun run(spec: KClass<*>) =
        EngineTestKit.engine("kotest")
            .selectors(DiscoverySelectors.selectClass(spec.java))
            .execute()

    @Test
    fun `setting on fails the spec but not the test`() {
        System.setProperty(property, "true")

        val result = run(WithReportError::class)

        assertSoftly(result) {
            testEvents().succeeded().count() shouldBe 1L
            containerEvents().failed().list().single().payload.get().shouldBeInstanceOf<TestExecutionResult>()
                .throwable.get().message shouldContain "Kensa report has errors in 1 test of WithReportError"
        }
    }

    @Test
    fun `setting off changes nothing`() {
        System.setProperty(property, "false")

        val result = run(WithReportError::class)

        assertSoftly(result) {
            testEvents().succeeded().count() shouldBe 1L
            containerEvents().failed().count() shouldBe 0L
        }
    }

    @Test
    fun `setting on with no errors passes the spec`() {
        System.setProperty(property, "true")

        val result = run(WithoutReportError::class)

        assertSoftly(result) {
            testEvents().succeeded().count() shouldBe 1L
            containerEvents().failed().count() shouldBe 0L
        }
    }
}
