package example.kotest

import dev.kensa.Action
import dev.kensa.GivensContext
import dev.kensa.Highlight
import dev.kensa.kotest.KensaTest

class Unrenderable

class WithReportError : KensaTest() {
    @Highlight
    private val unrenderable = Unrenderable()

    @Test
    fun passesWithAReportError() {
        given(somethingWith(unrenderable))
    }

    private fun somethingWith(value: Unrenderable) = Action<GivensContext> {}
}
