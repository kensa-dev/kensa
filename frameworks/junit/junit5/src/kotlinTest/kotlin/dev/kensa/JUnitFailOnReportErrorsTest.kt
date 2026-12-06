package dev.kensa

import dev.kensa.KensaTestExecutor.executeAllTestsIn
import dev.kensa.example.KotlinWithReportErrorTest
import dev.kensa.example.KotlinWithUnfoundSourceTest
import dev.kensa.example.KotlinWithSinglePassingTest
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.longs.shouldBeExactly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.readText

internal class JUnitFailOnReportErrorsTest : JUnitTestBase("Kotlin") {

    @AfterEach
    fun afterEach() {
        ThreadLocalKensaConfigurationProvider.remove()
    }

    @Test
    fun failsTheClassButNotTheTestWhenOn() {
        testConfiguration {
            sourceLocations = listOf(Path("src/kotlinExample/kotlin"))
            failOnReportErrors = true
        }

        val summary = executeAllTestsIn(KotlinWithReportErrorTest::class.java)

        assertSoftly(summary) {
            testsSucceededCount shouldBeExactly 1
            testsFailedCount shouldBeExactly 0
            containersFailedCount shouldBeExactly 1
            failures.single().exception.message.shouldNotBeNull().should { message ->
                message shouldContain "Kensa report has errors in 1 test of KotlinWithReportErrorTest"
                message shouldContain "passesWithAReportError  render error (ParameterFixture)"
            }
        }
        kensaOutputDir.resolve(Path("results", "${KotlinWithReportErrorTest::class.java.name}.json")).exists() shouldBe true
    }

    @Test
    fun changesNothingWhenOff() {
        testConfiguration {
            sourceLocations = listOf(Path("src/kotlinExample/kotlin"))
        }

        val summary = executeAllTestsIn(KotlinWithReportErrorTest::class.java)

        summary.testsSucceededCount shouldBeExactly 1
        summary.totalFailureCount shouldBeExactly 0
        kensaOutputDir.resolve(Path("results", "${KotlinWithReportErrorTest::class.java.name}.json")).exists() shouldBe true
        kensaOutputDir.resolve("run.json").readText() shouldContain "\"classes\":1"
    }

    @Test
    fun passesTheClassWhenOnAndThereAreNoErrors() {
        testConfiguration {
            sourceLocations = listOf(Path("src/kotlinExample/kotlin"))
            failOnReportErrors = true
        }

        val summary = executeAllTestsIn(KotlinWithSinglePassingTest::class.java)

        summary.testsSucceededCount shouldBeExactly 1
        summary.totalFailureCount shouldBeExactly 0
    }

    @Test
    fun failsTheClassWhenOnAndTheSourceIsNotFound() {
        testConfiguration {
            sourceLocations = listOf(Path("src/kotlinExample/kotlin"))
            failOnReportErrors = true
        }

        val summary = executeAllTestsIn(KotlinWithUnfoundSourceTest::class.java)

        assertSoftly(summary) {
            testsSucceededCount shouldBeExactly 1
            containersFailedCount shouldBeExactly 1
            failures.single().exception.message.shouldNotBeNull() shouldContain "passesButItsSourceIsNotFound  Kensa was unable to parse this test"
        }
    }
}
