package dev.kensa.example

import dev.kensa.Highlight
import dev.kensa.RenderedValue

class KotlinWithThrowingHighlightInNoSentence {

    @get:RenderedValue
    val healthy = "fine"

    @get:Highlight
    val unusedHighlightedBroken: String get() = throw IllegalStateException("unused highlight is broken")

    fun highlightedBrokenUsedInNoSentence() {
        step(healthy)
    }

    private fun step(value: Any?) = Unit
}
