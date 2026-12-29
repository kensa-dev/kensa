package dev.kensa.example

import dev.kensa.Action
import dev.kensa.ActionContext
import dev.kensa.RenderedValue
import dev.kensa.ExpandableSentence

companion val String.shout: String
    get() = uppercase()

private companion fun String.whisper(): String = lowercase()

class KotlinWithCompanionBlock {

    companion {
        const val GREETING = "hello"

        val companion = "soft keyword"

        fun companion() = companion
    }

    companion {
        @RenderedValue
        fun renderedFunction() = "rendered"

        @ExpandableSentence
        fun expandable() {
            whenever(someActionIsPerformed())
        }
    }

    fun stepsAroundCompanion() {
        whenever(someActionIsPerformed())
        expandable()
        whenever(renderedFunction())
    }

    companion {
        private fun whenever(value: Any) = Unit
        private fun someActionIsPerformed() = Action<ActionContext> { }
    }

    companion object Named {
        fun unaffected() = 1
    }
}
