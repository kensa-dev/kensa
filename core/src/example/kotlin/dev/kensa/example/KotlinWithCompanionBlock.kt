package dev.kensa.example

import dev.kensa.Action
import dev.kensa.ActionContext
import dev.kensa.RenderedValue
import dev.kensa.ExpandableSentence

// Compiled stand-in: the source Kensa parses for this class is in test resources, as companion blocks need a compiler flag.
class KotlinWithCompanionBlock {

    @RenderedValue
    fun renderedFunction() = "rendered"

    @ExpandableSentence
    fun expandable() {
        whenever(someActionIsPerformed())
    }

    fun stepsAroundCompanion() {
        whenever(someActionIsPerformed())
        expandable()
        whenever(renderedFunction())
    }

    private fun whenever(value: Any) = Unit
    private fun someActionIsPerformed() = Action<ActionContext> { }
}
