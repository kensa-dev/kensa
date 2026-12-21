package dev.kensa.example

import dev.kensa.RenderedHintStrategy.HintFromProperty
import dev.kensa.RenderedValueStrategy.UseIdentifierName
import dev.kensa.RenderedValueWithHint

class ThrowingHintField {
    val path: String get() = throw IllegalStateException("hint is broken")
}

@RenderedValueWithHint(type = ThrowingHintField::class, valueStrategy = UseIdentifierName, hintParam = "path", hintStrategy = HintFromProperty)
class KotlinWithThrowingHint {

    val hintedField = ThrowingHintField()

    fun hintedFieldInTheMiddle() {
        hintedField of "expected"
    }

    private infix fun ThrowingHintField.of(value: String) = this
}
