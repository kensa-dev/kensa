package dev.kensa.parse.kotlin

import dev.kensa.parse.Event
import dev.kensa.parse.Event.MultilineString
import dev.kensa.parse.LocatedEvent.Literal.StringLiteral
import dev.kensa.parse.Location
import dev.kensa.parse.kotlin.KotlinParser.MultiLineStrText
import dev.kensa.parse.kotlin.KotlinParser.MultiLineStringContentContext
import dev.kensa.parse.kotlin.KotlinParser.MultiLineStringLiteralContext
import dev.kensa.parse.kotlin.KotlinParser.MultiLineStringQuote
import dev.kensa.parse.kotlin.KotlinParser.TRIPLE_QUOTE_CLOSE
import org.antlr.v4.runtime.tree.ParseTree
import org.antlr.v4.runtime.tree.TerminalNode

// The lexer splits a raw string at each quote, and puts one that ends the text into the closing delimiter.
internal fun TerminalNode.asRawStringText(): Event? {
    val literal = parent as? MultiLineStringLiteralContext ?: parent.parent as? MultiLineStringLiteralContext ?: return null
    val parts = literal.children
    val start = parts.indexOf(if (parent === literal) this else parent)
    if (rawText() == null || parts[start - 1].rawText() != null) return null

    val run = parts.subList(start, parts.size).asSequence().map { it.rawText() }.takeWhile { it != null }.toList()
    val lines = run.joinToString("").lines()
    val isFirst = start == 1
    val isLast = parts.subList(start + run.size, parts.size).all { it is TerminalNode && it.symbol.type == TRIPLE_QUOTE_CLOSE }
    val dropFirst = isFirst && lines.size > 1 && lines.first().isBlank()
    val dropLast = isLast && lines.size > 1 && lines.last().isBlank()
    val shown = lines.drop(if (dropFirst) 1 else 0).dropLast(if (dropLast) 1 else 0)

    return when {
        shown.isEmpty() || shown == listOf("") -> null
        shown.size > 1 || (isFirst && isLast && lines.size > 1) -> MultilineString(shown.joinToString("\n"))
        dropFirst -> shown.single().trimStart().let { StringLiteral(Location(symbol.line + 1, shown.single().length - it.length), it) }
        else -> StringLiteral(Location(symbol.line, symbol.charPositionInLine), shown.single())
    }
}

private fun ParseTree.rawText(): String? = when (this) {
    is MultiLineStringContentContext -> getChild(0).rawText()
    is TerminalNode -> when (symbol.type) {
        MultiLineStrText, MultiLineStringQuote -> text
        TRIPLE_QUOTE_CLOSE -> text.dropLast(3).ifEmpty { null }
        else -> null
    }
    else -> null
}
