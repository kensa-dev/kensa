package dev.kensa.parse.kotlin

import dev.kensa.Configuration
import dev.kensa.context.ExpandableInvocationContext
import dev.kensa.context.ExpandableInvocationContextHolder
import dev.kensa.example.KotlinWithCompanionBlock
import dev.kensa.parse.CompositeParserDelegate
import dev.kensa.parse.MethodParser
import dev.kensa.parse.ParserCache
import dev.kensa.util.findMethod
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.antlr.v4.runtime.CharStreams
import org.antlr.v4.runtime.CommonTokenStream
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

internal class KotlinCompanionBlockTest {

    private val configuration = Configuration().apply { sourceLocations = listOf(Path("src/test/resources/companion-block")) }

    private val parsed by lazy {
        MethodParser(
            ParserCache(),
            configuration,
            CompositeParserDelegate(
                configuration.sourceCode,
                listOf(
                    KotlinParserDelegate(
                        { it.simpleIdentifier().text == "stepsAroundCompanion" },
                        configuration.antlrErrorListenerDisabled,
                        configuration.antlrPredicationMode,
                        configuration.sourceCode
                    )
                )
            )
        ).parse(KotlinWithCompanionBlock::class.java.findMethod("stepsAroundCompanion"))
    }

    @Test
    fun `the source parses without syntax errors`() {
        val source = Path("src/test/resources/companion-block/dev/kensa/example/KotlinWithCompanionBlock.kt")
        val parser = KotlinParser(CommonTokenStream(KensaKotlinLexer(CharStreams.fromPath(source))))

        parser.kotlinFile()

        parser.numberOfSyntaxErrors shouldBe 0
    }

    @Test
    fun `a test method in a class with companion blocks is found and parsed`() {
        parsed.parseErrors.shouldBeEmpty()
        parsed.sentences shouldHaveSize 3
    }

    @Test
    fun `an expandable sentence inside a companion block is found`() {
        parsed.expandableMethods["expandable"].shouldNotBeNull().sentences shouldHaveSize 1
    }

    @Test
    fun `a rendered value function inside a companion block is found`() {
        parsed.methods.keys shouldContainExactly setOf("renderedFunction", "expandable")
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
