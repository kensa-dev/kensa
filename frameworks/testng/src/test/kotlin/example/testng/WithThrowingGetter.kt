package example.testng

import dev.kensa.Action
import dev.kensa.GivensContext
import dev.kensa.RenderedValue
import dev.kensa.testng.KensaTest
import org.testng.annotations.Test

class WithThrowingGetter : KensaTest {
    private var reads = 0

    @get:RenderedValue
    private val unavailable: String
        get() = if (reads++ == 0) "available" else throw IllegalStateException("getter is broken")

    @Test
    fun passesWithAThrowingGetter() {
        given(somethingWith(unavailable))
    }

    private fun somethingWith(value: String) = Action<GivensContext> {}
}
