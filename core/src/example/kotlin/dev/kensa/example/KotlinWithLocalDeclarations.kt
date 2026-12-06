package dev.kensa.example

import dev.kensa.Action
import dev.kensa.ActionContext

class KotlinWithLocalDeclarations {

    fun localLambda() {
        val increment = { i: Int -> i + 1 }
        whenever(someActionIsPerformed())
    }

    fun localLambdaInTheMiddle() {
        whenever(someActionIsPerformed())
        val increment = { i: Int -> i + 1 }
        whenever(someActionIsPerformed())
    }

    fun localFunction() {
        fun inner() = 3
        whenever(someActionIsPerformed())
    }

    fun localFunctionWithBlockBody() {
        whenever(someActionIsPerformed())
        fun inner(): Int {
            val y = 4
            return y
        }
        whenever(someActionIsPerformed())
    }

    private fun whenever(action: Action<ActionContext>) = Unit
    private fun someActionIsPerformed() = Action<ActionContext> { }
}
