package example.kotest

import dev.kensa.Action
import dev.kensa.GivensContext
import dev.kensa.Highlight
import dev.kensa.kotest.KensaTest
import io.kotest.core.spec.IsolationMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

class IsolatedExample : KensaTest() {
    override fun isolationMode() = IsolationMode.InstancePerRoot

    @Test
    fun first() {
        given(anOrder())
    }

    @Test
    fun second() {
        given(anOrder())
    }

    private fun anOrder() = Action<GivensContext> {}
}

class IsolatedWithReportError : KensaTest() {
    @Highlight
    private val unrenderable = Unrenderable()

    override fun isolationMode() = IsolationMode.InstancePerRoot

    @Test
    fun first() {
        given(somethingWith(unrenderable))
    }

    @Test
    fun second() {
        given(somethingWith(unrenderable))
    }

    private fun somethingWith(value: Unrenderable) = Action<GivensContext> {}
}

class ThreadChangingExample : KensaTest() {
    @Test
    suspend fun changesThread() {
        withContext(Dispatchers.IO) {
            delay(5.milliseconds)
            given(anOrder())
        }
        delay(5.milliseconds)
        whenever { outputs.put("after", "resumed") }
    }

    private fun anOrder() = Action<GivensContext> {}
}
