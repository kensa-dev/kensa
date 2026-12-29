package dev.kensa.parse.kotlin

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.antlr.v4.runtime.BaseErrorListener
import org.antlr.v4.runtime.CharStreams
import org.antlr.v4.runtime.CommonTokenStream
import org.antlr.v4.runtime.ParserRuleContext
import org.antlr.v4.runtime.RecognitionException
import org.antlr.v4.runtime.Recognizer
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class KotlinGrammarTest {

    private class Parsed(val file: KotlinParser.KotlinFileContext, val errors: List<String>)

    private fun parse(source: String): Parsed {
        val errors = mutableListOf<String>()
        val listener = object : BaseErrorListener() {
            override fun syntaxError(recognizer: Recognizer<*, *>?, offendingSymbol: Any?, line: Int, column: Int, msg: String?, e: RecognitionException?) {
                errors.add("$line:$column $msg")
            }
        }
        val lexer = KensaKotlinLexer(CharStreams.fromString(source)).apply { removeErrorListeners(); addErrorListener(listener) }
        val parser = KotlinParser(CommonTokenStream(lexer)).apply { removeErrorListeners(); addErrorListener(listener) }
        return Parsed(parser.kotlinFile(), errors)
    }

    private inline fun <reified T : ParserRuleContext> ParserRuleContext.all(): List<T> = descendants().filterIsInstance<T>().toList()

    private fun ParserRuleContext.descendants(): Sequence<ParserRuleContext> =
        sequenceOf(this) + children.orEmpty().asSequence().filterIsInstance<ParserRuleContext>().flatMap { it.descendants() }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "companion {}",
            "companion\n\n {\n fun f() = 1\n }",
            "companion { val a = 1 }\n companion { fun f() = a }",
            "val before = 1\n companion { const val A = \"a\" }\n companion object { val b = 2 }",
        ]
    )
    fun `parses companion blocks as class members`(members: String) {
        val parsed = parse("class Host {\n $members\n}\n")

        parsed.errors.shouldBeEmpty()
        parsed.file.all<KotlinParser.CompanionBlockContext>().size shouldBe Regex("companion\\s*\\{").findAll(members).count()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "companion val String.first: Char get() = this[0]",
            "companion\nfun String.f() = this",
            "private companion var MutableList<String>.tail: String\n get() = last()\n set(value) { add(value) }",
            "public companion fun <T> Host.f(value: T): T = value",
            "companion inline fun Host.f() = 1",
            "companion private const val Host.K = 1",
            "@Mark companion @Other fun Host.f() = 1",
            "context(logger: Logger)\ncompanion fun Host.f() = 1",
        ]
    )
    fun `parses top level companion extensions`(declaration: String) {
        val parsed = parse("$declaration\n")

        parsed.errors.shouldBeEmpty()
        parsed.file.all<KotlinParser.CompanionModifierContext>().size shouldBe 1
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "class Host { companion object { fun f() = 1 } }",
            "class Host { private companion data object Named : Parent { } }",
            "val companion = 1\nfun companion() = companion",
            "fun f() { companion { }\n companion()\n companion = 1\n val x = companion\n val y = 2 }",
        ]
    )
    fun `companion objects and uses of companion as a name parse as before`(source: String) {
        val parsed = parse("$source\n")

        parsed.errors.shouldBeEmpty()
        parsed.file.all<KotlinParser.CompanionBlockContext>().shouldBeEmpty()
        parsed.file.all<KotlinParser.CompanionModifierContext>().shouldBeEmpty()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "val x = other\n (val a, val b) = pair",
            "call()\n [val a, val b] = list",
            "@Suppress(\"x\")\n (val a) = pair",
            "call(); (var a: Int = b) = pair",
        ]
    )
    fun `a destructuring statement starts a new statement`(statements: String) {
        val parsed = parse("fun f() {\n $statements\n}\n")

        parsed.errors.shouldBeEmpty()
        parsed.file.all<KotlinParser.FullMultiPropertyDeclarationContext>().size shouldBe 1
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "val x = other\n (a).run()",
            "call()\n [a, b].forEach { }",
            "val x = [a, b]",
            "list.forEach { [a, b] }",
            "list.map { (a) }",
        ]
    )
    fun `parenthesised expressions and collection literals are not destructuring`(statements: String) {
        val parsed = parse("fun f() {\n $statements\n}\n")

        parsed.errors.shouldBeEmpty()
        parsed.file.all<KotlinParser.FullMultiPropertyDeclarationContext>().shouldBeEmpty()
        parsed.file.all<KotlinParser.MultiVariableDeclarationContext>().shouldBeEmpty()
    }
}
