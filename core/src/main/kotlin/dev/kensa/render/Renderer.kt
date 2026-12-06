package dev.kensa.render

import dev.kensa.render.Language.PlainText
import dev.kensa.util.Attributes
import dev.kensa.util.NamedValue

enum class Language(val value: String) {
    Json("json"),
    PlainText("plainText"),
    Xml("xml");
}

fun interface ValueRenderer<T> {
    fun render(value: T): String
}

interface InteractionRenderer<T> {
    fun render(value: T, attributes: Attributes): List<RenderedInteraction>
    fun renderAttributes(value: T): List<RenderedAttributes>

    /**
     * Renders the attribute groups for [value] given the attributes of the captured entry. Defaults to [renderAttributes] with the value alone.
     */
    fun renderAttributes(value: T, attributes: Attributes): List<RenderedAttributes> = renderAttributes(value)
}

data class RenderedInteraction(val name: String, val value: String, val language: Language = PlainText)
data class RenderedAttributes(val name: String, val attributes: Set<NamedValue>)
