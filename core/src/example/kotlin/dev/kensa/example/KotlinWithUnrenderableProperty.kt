package dev.kensa.example

import dev.kensa.Highlight
import dev.kensa.RenderedValue

class KotlinWithUnrenderableProperty {

    @get:[Highlight RenderedValue]
    val order = Unrenderable()

    fun usedInSecondSentence() {
        step("before")
        step(order)
    }

    fun usedInTwoSentences() {
        step("before")
        step(order)
        step(order)
    }

    fun usedWithAPath() {
        step("before")
        step(order.currency)
    }

    fun usedInNoSentence() {
        step("before")
    }

    fun nameAppearsAsLiteralBeforeUse() {
        step("order")
        step("order:x")
        step(order)
    }

    fun shadowedByAParameter(@RenderedValue order: String) {
        step("before")
        step(order)
    }

    private fun step(value: Any?) = Unit
}
