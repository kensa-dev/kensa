package dev.kensa.parse.kotlin

import dev.kensa.parse.Event
import dev.kensa.parse.Event.MultilineString
import dev.kensa.parse.LocatedEvent.Literal.StringLiteral
import dev.kensa.parse.Location
import dev.kensa.parse.kotlin.KotlinParser.MultiLineStrText
import dev.kensa.parse.kotlin.KotlinParser.MultiLineStringLiteralContext
import dev.kensa.parse.kotlin.KotlinParser.MultiLineStringQuote
import dev.kensa.parse.kotlin.KotlinParser.TRIPLE_QUOTE_CLOSE
import org.antlr.v4.runtime.tree.ParseTree
import org.antlr.v4.runtime.tree.TerminalNode

// The lexer splits a raw string at each quote, and puts one that ends the text into the closing delimiter.
// The first node of a run of text stands for all of it; the rest give null.
internal fun TerminalNode.asRawStringText(): Event? {
    val literal = parent as? MultiLineStringLiteralContext ?: parent.parent as? MultiLineStringLiteralContext ?: return null
    val parts = literal.children.map { (it as? KotlinParser.MultiLineStringContentContext)?.getChild(0) ?: it }
    val index = parts.indexOfFirst { it === this }
    if (rawText() == null || parts[index - 1].rawText() != null) return null

    val run = parts.drop(index).takeWhile { it.rawText() != null }
    val lines = run.joinToString("") { it.rawText()!! }.lines()
    val dropFirst = index == 1 && lines.size > 1 && lines.first().isBlank()
    val reachesEnd = parts.drop(index + run.size).all { it is TerminalNode && it.symbol.type == TRIPLE_QUOTE_CLOSE }
    val dropLast = reachesEnd && lines.size > 1 && lines.last().isBlank()
    val shown = lines.drop(if (dropFirst) 1 else 0).dropLast(if (dropLast) 1 else 0)
    val isWholeString = index == 1 && reachesEnd

    return when {
        shown.isEmpty() || shown == listOf("") -> null
        shown.size > 1 || (isWholeString && lines.size > 1) -> MultilineString(shown.joinToString("\n"))
        else -> StringLiteral(Location(symbol.line, symbol.charPositionInLine), if (dropFirst) shown.single().trimStart() else shown.single())
    }
}

private fun ParseTree.rawText(): String? = (this as? TerminalNode)?.run {
    when (symbol.type) {
        MultiLineStrText, MultiLineStringQuote -> text
        TRIPLE_QUOTE_CLOSE -> text.dropLast(3).ifEmpty { null }
        else -> null
    }
}
