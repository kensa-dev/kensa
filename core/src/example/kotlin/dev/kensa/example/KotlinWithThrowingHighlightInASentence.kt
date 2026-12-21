package dev.kensa.example

import dev.kensa.Highlight
import dev.kensa.RenderedValue

class KotlinWithThrowingHighlightInASentence {

    @get:RenderedValue
    val healthy = "fine"

    @get:[Highlight RenderedValue]
    val highlightedBroken: String get() = throw IllegalStateException("highlight is broken")

    fun highlightedBrokenUsedInASentence() {
        step(healthy)
        step(highlightedBroken)
    }

    private fun step(value: Any?) = Unit
}
