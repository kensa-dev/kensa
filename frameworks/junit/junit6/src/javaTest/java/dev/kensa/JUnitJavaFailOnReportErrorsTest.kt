package dev.kensa

import dev.kensa.KensaTestExecutor.executeAllTestsIn
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.longs.shouldBeExactly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

internal class JUnitJavaFailOnReportErrorsTest : JUnitTestBase("Java") {

    private val unfoundSource = Class.forName("dev.kensa.example.JavaWithUnfoundSourceTest")

    @AfterEach
    fun afterEach() {
        ThreadLocalKensaConfigurationProvider.remove()
    }

    @Test
    fun `aJavaTestWhoseSourceIsNotFoundFailsItsClassWhenOn`() {
        testConfiguration {
            sourceLocations = listOf(Path("src/javaExample/java"))
            failOnReportErrors = true
        }

        val summary = executeAllTestsIn(unfoundSource)

        assertSoftly(summary) {
            testsSucceededCount shouldBeExactly 1
            containersFailedCount shouldBeExactly 1
            failures.single().exception.message.shouldNotBeNull() shouldContain "passesButItsSourceIsNotFound  Kensa was unable to parse this test"
        }
    }

    @Test
    fun `aJavaTestWhoseSourceIsNotFoundChangesNothingWhenOff`() {
        testConfiguration {
            sourceLocations = listOf(Path("src/javaExample/java"))
        }

        executeAllTestsIn(unfoundSource).totalFailureCount shouldBeExactly 0
    }
}
