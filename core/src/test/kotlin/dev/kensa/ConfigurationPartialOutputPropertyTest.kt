package dev.kensa

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceAccessMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock(value = Resources.SYSTEM_PROPERTIES, mode = ResourceAccessMode.READ_WRITE)
class ConfigurationPartialOutputPropertyTest {

    private var saved: String? = null

    @BeforeEach
    fun snapshotProperty() {
        saved = System.getProperty("kensa.output.partial")
    }

    @AfterEach
    fun restoreProperty() {
        saved.let { if (it == null) System.clearProperty("kensa.output.partial") else System.setProperty("kensa.output.partial", it) }
    }

    @Test
    fun `partial output is off when the property is absent`() {
        System.clearProperty("kensa.output.partial")

        Configuration().partialOutput shouldBe false
    }

    @Test
    fun `partial output is off when the property is false`() {
        System.setProperty("kensa.output.partial", "false")

        Configuration().partialOutput shouldBe false
    }

    @Test
    fun `partial output is on when the property is true`() {
        System.setProperty("kensa.output.partial", "true")

        Configuration().partialOutput shouldBe true
    }
}
