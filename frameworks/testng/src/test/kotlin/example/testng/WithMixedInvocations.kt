package example.testng

import dev.kensa.Action
import dev.kensa.GivensContext
import dev.kensa.Highlight
import dev.kensa.testng.KensaTest
import org.testng.annotations.DataProvider
import org.testng.annotations.Test

class OnceUnrenderable

class WithMixedInvocations : KensaTest {

    @Test(dataProvider = "values")
    fun runsPerValue(@Highlight value: Any) {
        given(somethingWith(value))
    }

    @DataProvider(name = "values")
    fun values(): Array<Array<Any>> = arrayOf(arrayOf("fine"), arrayOf(OnceUnrenderable()))

    private fun somethingWith(value: Any) = Action<GivensContext> {}
}
