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
class ConfigurationFailOnReportErrorsTest {

    private val property = "kensa.fail.on.report.errors"
    private var saved: String? = null

    @BeforeEach
    fun snapshotProperty() {
        saved = System.getProperty(property)
        System.clearProperty(property)
    }

    @AfterEach
    fun restoreProperty() {
        saved.let { if (it == null) System.clearProperty(property) else System.setProperty(property, it) }
    }

    @Test
    fun `the property turns it on`() {
        System.setProperty(property, "true")

        Configuration().failOnReportErrors shouldBe true
    }

    @Test
    fun `the property set to false beats the configurator`() {
        System.setProperty(property, "false")
        val config = Configuration().apply { failOnReportErrors = true }

        config.failOnReportErrors shouldBe false
    }

    @Test
    fun `the property set to true beats the configurator`() {
        System.setProperty(property, "true")
        val config = Configuration().apply { failOnReportErrors = false }

        config.failOnReportErrors shouldBe true
    }

    @Test
    fun `a blank property is ignored`() {
        System.setProperty(property, " ")
        val config = Configuration().apply { failOnReportErrors = true }

        config.failOnReportErrors shouldBe true
    }
}
