package example.testng

import dev.kensa.testng.KensaTest
import org.testng.annotations.Test

class WithoutReportError : KensaTest {
    @Test
    fun passes() = Unit
}
