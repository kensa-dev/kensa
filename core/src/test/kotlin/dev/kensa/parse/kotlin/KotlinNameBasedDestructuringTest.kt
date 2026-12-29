package dev.kensa.parse.kotlin

import dev.kensa.Configuration
import dev.kensa.context.ExpandableInvocationContext
import dev.kensa.context.ExpandableInvocationContextHolder
import dev.kensa.example.KotlinWithNameBasedDestructuring
import dev.kensa.parse.CompositeParserDelegate
import dev.kensa.parse.MethodParser
import dev.kensa.parse.ParsedMethod
import dev.kensa.parse.ParserCache
import dev.kensa.util.findMethod
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import kotlin.io.path.Path

internal class KotlinNameBasedDestructuringTest {

    private val configuration = Configuration().apply { sourceLocations = listOf(Path("src/example/kotlin")) }

    private val step = "When some action is performed"

    private fun parse(name: String): ParsedMethod =
        MethodParser(
            ParserCache(),
            configuration,
            CompositeParserDelegate(
                configuration.sourceCode,
                listOf(
                    KotlinParserDelegate(
                        { it.simpleIdentifier().text == name },
                        configuration.antlrErrorListenerDisabled,
                        configuration.antlrPredicationMode,
                        configuration.sourceCode
                    )
                )
            )
        ).parse(KotlinWithNameBasedDestructuring::class.java.findMethod(name))

    private fun ParsedMethod.lines(): List<String> =
        sentences.map { sentence -> sentence.tokens.map { it.template }.filter { it.isNotBlank() }.joinToString(" ") }

    @Test
    fun `old style destructuring renders its names and value`() {
        parse("positionalParentheses").lines() shouldBe listOf(step, "name age = person", step)
    }

    @ParameterizedTest
    @CsvSource(
        "nameBased, name age = person",
        "nameBasedRenaming, who years int = person",
        "nameBasedOverSeveralLines, name age = person",
        "positionalBrackets, first second string = letters",
        "positionalBracketsShortForm, first second string = letters",
    )
    fun `a destructuring declaration renders like the old style and keeps the steps either side`(name: String, declaration: String) {
        val parsed = parse(name)

        parsed.parseErrors.shouldBeEmpty()
        parsed.lines() shouldBe listOf(step, declaration, step)
    }

    @ParameterizedTest
    @CsvSource(
        "nameBasedLambda, oldStyleLambda",
        "nameBasedTypedLambda, oldStyleTypedLambda",
        "bracketLambda, oldStylePairLambda",
        "bracketShortFormLambda, oldStylePairLambda",
    )
    fun `a destructuring lambda parameter cannot be rendered, as in the old style, and keeps the steps either side`(name: String, oldStyle: String) {
        val parsed = parse(name)
        val expected = parse(oldStyle)

        parsed.lines() shouldHaveSize 3
        parsed.lines().filter { it == step } shouldHaveSize 2
        parsed.parseErrors.size shouldBe expected.parseErrors.size
    }

    @ParameterizedTest
    @ValueSource(strings = ["nameBasedLoop", "bracketLoop", "bracketShortFormLoop"])
    fun `a destructuring for loop cannot be rendered, as in the old style, and keeps the steps either side`(name: String) {
        val parsed = parse(name)
        val expected = parse("oldStyleLoop")

        parsed.lines().filter { it == step } shouldHaveSize 2
        parsed.parseErrors.size shouldBe expected.parseErrors.size
        parsed.lines().size shouldBe expected.lines().size
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun bindInvocationContext() {
            ExpandableInvocationContextHolder.bindToCurrentThread(ExpandableInvocationContext())
        }

        @AfterAll
        @JvmStatic
        fun clearInvocationContext() {
            ExpandableInvocationContextHolder.clearFromThread()
        }
    }
}
