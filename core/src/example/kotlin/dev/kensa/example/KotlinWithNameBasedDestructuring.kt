package dev.kensa.example

import dev.kensa.Action
import dev.kensa.ActionContext

class KotlinWithNameBasedDestructuring {

    data class Person(val name: String, val age: Int)

    private val person = Person("Ada", 36)
    private val people = listOf(person)
    private val letters = listOf("a", "b")
    private val pairs = listOf(letters)

    fun positionalParentheses() {
        whenever(someActionIsPerformed())
        val (name, age) = person
        whenever(someActionIsPerformed())
    }

    fun nameBased() {
        whenever(someActionIsPerformed())
        (val name, val age) = person
        whenever(someActionIsPerformed())
    }

    fun nameBasedRenaming() {
        whenever(someActionIsPerformed())
        (val who = name, var years: Int = age,) = person
        whenever(someActionIsPerformed())
    }

    fun nameBasedOverSeveralLines() {
        whenever(someActionIsPerformed())
        (
            val name,
            val age,
        ) = person
        whenever(someActionIsPerformed())
    }

    fun positionalBrackets() {
        whenever(someActionIsPerformed())
        [val first, var second: String] = letters
        whenever(someActionIsPerformed())
    }

    fun positionalBracketsShortForm() {
        whenever(someActionIsPerformed())
        val [first, second: String] = letters
        whenever(someActionIsPerformed())
    }

    fun oldStyleLambda() {
        whenever(someActionIsPerformed())
        people.forEach { (name, years) -> println(name) }
        whenever(someActionIsPerformed())
    }

    fun nameBasedLambda() {
        whenever(someActionIsPerformed())
        people.forEach { (val name, val years = age) -> println(name) }
        whenever(someActionIsPerformed())
    }

    fun oldStyleTypedLambda() {
        whenever(someActionIsPerformed())
        people.forEach { (name, years): Person -> println(name) }
        whenever(someActionIsPerformed())
    }

    fun nameBasedTypedLambda() {
        whenever(someActionIsPerformed())
        people.forEach { (val name, val years = age): Person -> println(name) }
        whenever(someActionIsPerformed())
    }

    fun oldStylePairLambda() {
        whenever(someActionIsPerformed())
        pairs.forEach { (first, second) -> println(first) }
        whenever(someActionIsPerformed())
    }

    fun bracketLambda() {
        whenever(someActionIsPerformed())
        pairs.forEach { [val first, val second] -> println(first) }
        whenever(someActionIsPerformed())
    }

    fun bracketShortFormLambda() {
        whenever(someActionIsPerformed())
        pairs.forEach { [first, second] -> println(first) }
        whenever(someActionIsPerformed())
    }

    fun oldStyleLoop() {
        whenever(someActionIsPerformed())
        for ((name, years) in people) {
            println(name)
        }
        whenever(someActionIsPerformed())
    }

    fun nameBasedLoop() {
        whenever(someActionIsPerformed())
        for ((val name, val years = age) in people) {
            println(name)
        }
        whenever(someActionIsPerformed())
    }

    fun bracketLoop() {
        whenever(someActionIsPerformed())
        for ([val first, val second] in pairs) {
            println(first)
        }
        whenever(someActionIsPerformed())
    }

    fun bracketShortFormLoop() {
        whenever(someActionIsPerformed())
        for ([first, second] in pairs) {
            println(first)
        }
        whenever(someActionIsPerformed())
    }

    private fun whenever(action: Action<ActionContext>) = Unit
    private fun someActionIsPerformed() = Action<ActionContext> { }
}
