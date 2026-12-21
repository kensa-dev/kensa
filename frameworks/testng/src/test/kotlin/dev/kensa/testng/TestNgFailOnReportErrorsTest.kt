package dev.kensa.testng

import dev.kensa.Kensa
import example.testng.OnceUnrenderable
import example.testng.Unrenderable
import example.testng.WithMixedInvocations
import example.testng.WithReportError
import example.testng.WithThrowingGetter
import example.testng.WithoutReportError
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceAccessMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.testng.ITestResult
import org.testng.TestListenerAdapter
import org.testng.TestNG
import java.nio.file.Files
import java.nio.file.Paths
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.readText

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock(value = Resources.SYSTEM_PROPERTIES, mode = ResourceAccessMode.READ_WRITE)
class TestNgFailOnReportErrorsTest {

    private val property = "kensa.fail.on.report.errors"
    private val outputDir = Paths.get("build", "testng-output")

    @BeforeEach
    fun configure() {
        Kensa.konfigure {
            sourceLocations = listOf(Path("src/test/kotlin"))
            renderers.addValueRenderer(Unrenderable::class.java) { throw IllegalStateException("cannot render") }
            val seen = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
            renderers.addValueRenderer(OnceUnrenderable::class.java) { if (seen.add(it)) throw IllegalStateException("cannot render once") else "rendered" }
            this.outputDir = this@TestNgFailOnReportErrorsTest.outputDir
        }
    }

    @AfterEach
    fun clear() {
        System.clearProperty(property)
    }

    private class Run(val adapter: TestListenerAdapter, val status: Int)

    private fun run(vararg classes: Class<*>): Run {
        val adapter = TestListenerAdapter()
        val testng = TestNG(false).apply {
            setTestClasses(arrayOf(*classes))
            setPreserveOrder(true)
            addListener(adapter)
            run()
        }
        return Run(adapter, testng.status)
    }

    private fun List<ITestResult>.names() = map { it.name }

    @Test
    fun `setting on fails the test with the errors and runs everything else`() {
        System.setProperty(property, "true")

        val run = run(WithReportError::class.java, WithoutReportError::class.java)

        assertSoftly(run) {
            adapter.failedTests.names() shouldContainExactlyInAnyOrder listOf("passesWithAReportError")
            adapter.failedTests.single().throwable.message shouldContain
                "Kensa report has errors in 1 test of WithReportError:\n  passesWithAReportError  render error (ValueResolution): cannot render"
            adapter.passedTests.names() shouldContainExactlyInAnyOrder listOf("passes")
            status shouldNotBe 0
        }
        outputDir.resolve("index.html").exists() shouldBe true
        Files.list(outputDir.resolve("results")).use { it.map { p -> p.fileName.toString() }.toList() } shouldContainExactlyInAnyOrder
            listOf("example.testng.WithReportError.json", "example.testng.WithoutReportError.json")
        outputDir.resolve("run.json").readText() shouldContain "\"classes\":2"
    }

    @Test
    fun `each data provider invocation is judged on its own`() {
        System.setProperty(property, "true")

        val run = run(WithMixedInvocations::class.java)

        assertSoftly(run.adapter) {
            failedTests.size shouldBe 1
            passedTests.size shouldBe 1
            failedTests.single().throwable.message shouldContain "runsPerValue  render error (ValueResolution): cannot render once"
        }
    }

    @Test
    fun `setting on fails a test whose getter throws while it is rendered`() {
        System.setProperty(property, "true")

        val run = run(WithThrowingGetter::class.java)

        assertSoftly(run) {
            adapter.failedTests.single().throwable.message shouldContain
                "passesWithAThrowingGetter  render error (ValueResolution): Could not resolve 'unavailable': getter is broken"
            status shouldNotBe 0
        }
    }

    @Test
    fun `setting off changes nothing`() {
        System.setProperty(property, "false")

        val run = run(WithReportError::class.java, WithoutReportError::class.java)

        assertSoftly(run) {
            adapter.failedTests.size shouldBe 0
            adapter.passedTests.size shouldBe 2
            status shouldBe 0
        }
    }
}
