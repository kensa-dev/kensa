package dev.kensa.example

import dev.kensa.ExpandableSentence
import dev.kensa.Highlight
import dev.kensa.RenderedValue

class Unrenderable {
    val currency = "GBP"
}

class KotlinWithUnrenderableParameter {

    fun usedInSecondSentence(@Highlight order: Unrenderable) {
        step("before")
        step(order)
    }

    fun usedInTwoSentences(@Highlight order: Unrenderable) {
        step("before")
        step(order)
        step(order)
    }

    fun usedWithAPath(@Highlight @RenderedValue order: Unrenderable) {
        step("before")
        step(order.currency)
    }

    fun usedInNoSentence(@Highlight order: Unrenderable) {
        step("before")
    }

    fun nameAppearsAsLiteralBeforeUse(@Highlight order: Unrenderable) {
        step("order")
        step("order:x")
        step(order)
    }

    fun usedAsExpandableArgument(@Highlight @RenderedValue order: Unrenderable) {
        step("before")
        anExpandable(order)
    }

    @ExpandableSentence
    private fun anExpandable(value: Any?) {
        step("inside")
    }

    private fun step(value: Any?) = Unit
}
