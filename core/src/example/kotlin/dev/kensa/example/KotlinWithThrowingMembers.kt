package dev.kensa.example

import dev.kensa.RenderedValue
import java.lang.reflect.InvocationTargetException
import java.util.function.Supplier

class Order {
    val total: String get() = throw IllegalStateException("total is unavailable")
    val currency = "GBP"
}

class KotlinWithThrowingMembers {

    @get:RenderedValue
    val healthy = "fine"

    @get:RenderedValue
    val brokenProperty: String get() = throw IllegalStateException("property is broken")

    @get:RenderedValue
    val brokenWithoutMessage: String get() = throw IllegalStateException()

    @get:RenderedValue
    val brokenWithNestedWrapper: String get() = throw InvocationTargetException(IllegalStateException("wrapped is broken"))

    @get:RenderedValue
    val brokenWithMissingMethod: String get() = throw NoSuchMethodException("not a real method")

    @RenderedValue
    fun brokenFunction(): String = throw IllegalStateException("function is broken")

    @get:RenderedValue
    val order = Order()

    @get:RenderedValue
    val brokenLambda: () -> String = { throw IllegalStateException("lambda is broken") }

    @get:RenderedValue
    val brokenSupplier: Supplier<String> = Supplier { throw IllegalStateException("supplier is broken") }

    @get:RenderedValue
    lateinit var unsetPublic: String

    @RenderedValue
    private lateinit var unsetPrivate: String

    @get:RenderedValue
    val readsUnsetLateinit: () -> String = { unsetPublic }

    fun brokenPropertyInTheMiddle() {
        step(healthy)
        step(brokenProperty)
        step(healthy)
    }

    fun brokenPropertyWithoutMessage() {
        step(brokenWithoutMessage)
    }

    fun brokenPropertyWithNestedWrapper() {
        step(brokenWithNestedWrapper)
    }

    fun brokenPropertyThrowingNoSuchMethod() {
        step(brokenWithMissingMethod)
    }

    fun brokenFunctionWithAPath() {
        step(healthy)
        step(brokenFunction().length)
        step(healthy)
    }

    fun brokenMemberOnAPath() {
        step(healthy)
        step(order.total)
        step(order.currency)
    }

    fun brokenMemberOnAParameterPath(@RenderedValue parameterOrder: Order) {
        step(healthy)
        step(parameterOrder.total)
        step(parameterOrder.currency)
    }

    fun sameBrokenPropertyInTwoSentences() {
        step(healthy)
        step(brokenProperty)
        step(brokenProperty)
    }

    fun brokenLambdaInTheMiddle() {
        step(healthy)
        step(brokenLambda)
        step(healthy)
    }

    fun brokenSupplierInTheMiddle() {
        step(healthy)
        step(brokenSupplier)
        step(healthy)
    }

    fun unsetLateinitInTheMiddle() {
        step(healthy)
        step(unsetPublic)
        step(unsetPrivate)
        step(healthy)
    }

    fun lambdaReadingUnsetLateinit() {
        step(healthy)
        step(readsUnsetLateinit)
        step(healthy)
    }

    private fun step(value: Any?) = Unit
}
