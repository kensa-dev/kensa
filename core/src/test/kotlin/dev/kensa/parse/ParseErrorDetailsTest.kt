package dev.kensa.parse

import dev.kensa.Configuration
import dev.kensa.context.ExpandableInvocationContext
import dev.kensa.context.ExpandableInvocationContextHolder
import dev.kensa.example.JavaWithUnparseableStatements
import dev.kensa.example.KotlinWithUnparseableStatements
import dev.kensa.fixture.Fixtures
import dev.kensa.outputs.CapturedOutputs
import dev.kensa.parse.Event.EnterMethod
import dev.kensa.parse.Event.ExitBlock
import dev.kensa.parse.Event.ExitStatement
import dev.kensa.parse.LocatedEvent.EnterStatement
import dev.kensa.parse.java.JavaParserDelegate
import dev.kensa.parse.kotlin.KotlinParserDelegate
import dev.kensa.sentence.Dictionary
import dev.kensa.sentence.SentenceBuilder
import dev.kensa.sentence.TemplateSentence
import dev.kensa.sentence.TemplateToken
import dev.kensa.state.TestInvocationContext
import dev.kensa.util.findMethod
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.lang.reflect.Method
import kotlin.io.path.Path

class ParseErrorDetailsTest {

    private val configuration = Configuration().apply {
        sourceLocations = listOf(Path("src/example/java"), Path("src/example/kotlin"))
    }

    private fun javaErrors(methodName: String): List<ParseError> =
        MethodParser(
            ParserCache(), configuration,
            CompositeParserDelegate(
                configuration.sourceCode,
                listOf(
                    JavaParserDelegate(
                        { it.methodHeader()?.methodDeclarator()?.identifier()?.text == methodName },
                        { false },
                        configuration.antlrErrorListenerDisabled,
                        configuration.antlrPredicationMode,
                        configuration.sourceCode
                    )
                )
            )
        ).parse(JavaWithUnparseableStatements::class.java.findMethod(methodName)).parseErrors

    private fun kotlinErrors(methodName: String): List<ParseError> =
        MethodParser(
            ParserCache(), configuration,
            CompositeParserDelegate(
                configuration.sourceCode,
                listOf(
                    KotlinParserDelegate(
                        { it.simpleIdentifier().text == methodName },
                        configuration.antlrErrorListenerDisabled,
                        configuration.antlrPredicationMode,
                        configuration.sourceCode
                    )
                )
            )
        ).parse(KotlinWithUnparseableStatements::class.java.findMethod(methodName)).parseErrors

    @Nested
    inner class JavaSource {

        @Test
        fun `error carries line, column and the statement text`() {
            assertSoftly(javaErrors("forLoop").single()) {
                lineNumber shouldBe 6
                column shouldBe 8
                message shouldBe "Could not parse: for (int i = 0; i < 3; i++) { System.out.println(i); }"
            }
        }

        @Test
        fun `detail keeps the parser's own text`() {
            javaErrors("forLoop").single().detail.shouldNotBeNull() shouldContain "No transition for state"
        }

        @Test
        fun `a statement spread over several lines collapses to one`() {
            assertSoftly(javaErrors("switchStatement").single()) {
                lineNumber shouldBe 13
                column shouldBe 8
                message shouldBe "Could not parse: switch (x) { case 1: break; default: break; }"
            }
        }

        @Test
        fun `a try statement is reported from its own first line`() {
            assertSoftly(javaErrors("tryCatch").single()) {
                lineNumber shouldBe 20
                column shouldBe 8
                message shouldStartWith "Could not parse: try {"
            }
        }
    }

    @Nested
    inner class KotlinSource {

        @Test
        fun `error carries line, column and the statement text`() {
            assertSoftly(kotlinErrors("forLoop").single()) {
                lineNumber shouldBe 6
                column shouldBe 8
                message shouldBe "Could not parse: for (i in 1..3) { println(i) }"
            }
        }

        @Test
        fun `detail keeps the parser's own text`() {
            kotlinErrors("whileLoop").single().detail.shouldNotBeNull() shouldContain "No transition for state"
        }

        @Test
        fun `a while loop is reported from its own line`() {
            assertSoftly(kotlinErrors("whileLoop").single()) {
                lineNumber shouldBe 12
                column shouldBe 8
                message shouldBe "Could not parse: while (false) { println(1) }"
            }
        }
    }

    @Nested
    inner class StateMachine {

        private val location = Location(lineNumber = 10, linePosition = 4)

        private fun newStateMachine(declarationLine: Int = -1) = ParserStateMachine(declarationLine) { isNote, loc -> SentenceBuilder(isNote, loc, Dictionary(), tabSize = 4) }

        private fun failingStatement(sourceText: String?): ParseError {
            val sm = newStateMachine()
            with(sm) {
                apply(EnterMethod)
                apply(EnterStatement(location, sourceText))
                apply(ExitBlock)
                apply(ExitStatement)
            }
            return sm.parseErrors.single()
        }

        @Test
        fun `message falls back when the statement text is unavailable`() {
            assertSoftly(failingStatement(null)) {
                message shouldBe "Could not parse this statement"
                column shouldBe 4
                detail.shouldNotBeNull() shouldContain "No transition for state"
            }
        }

        @Test
        fun `message falls back when the statement text is blank`() {
            failingStatement("  \n ").message shouldBe "Could not parse this statement"
        }

        @Test
        fun `message trims and collapses whitespace`() {
            failingStatement("  String   expected\n\t= \"Hello\"  ").message shouldBe "Could not parse: String expected = \"Hello\""
        }

        @Test
        fun `message caps a long statement with an ellipsis`() {
            val message = failingStatement("x".repeat(500)).message

            message shouldBe "Could not parse: " + "x".repeat(120) + "…"
        }

        @Test
        fun `error outside a statement has a column from the event and the fallback message`() {
            val sm = newStateMachine()
            with(sm) {
                apply(EnterMethod)
                apply(LocatedEvent.EnterMethodInvocation(Location(7, 3)))
            }

            assertSoftly(sm.parseErrors.single()) {
                lineNumber shouldBe 7
                column shouldBe 3
                message shouldBe "Could not parse this statement"
            }
        }

        @Test
        fun `error from an event with no location has no column`() {
            val sm = newStateMachine(7)
            with(sm) {
                apply(EnterMethod)
                apply(ExitBlock)
            }

            sm.parseErrors.single().column.shouldBeNull()
        }
    }

    @Nested
    inner class RenderErrors {

        @Suppress("unused")
        fun target(first: String) = Unit

        private val method: Method = RenderErrors::class.java.getDeclaredMethod("target", String::class.java)
        private val parsedParameter = ElementDescriptor.ParameterElementDescriptor("first", method.parameters.single(), 0)

        private fun parse(sentences: List<TemplateSentence>, descriptors: Map<String, ElementDescriptor> = emptyMap()): List<RenderError> {
            val parsedMethod = ParsedMethod(
                indexInSource = 0,
                name = "target",
                parameters = MethodParameters(descriptors),
                sentences = sentences,
                expandableMethods = emptyMap(),
                properties = emptyMap(),
                methods = emptyMap()
            )
            val methodParser: MethodParser = mock { on { parse(any()) } doReturn parsedMethod }
            val context = TestInvocationContext(
                instance = this,
                method = method,
                arguments = emptyArray(),
                displayName = "test",
                startTimeMs = 0L,
                fixtures = Fixtures(),
                capturedOutputs = CapturedOutputs()
            )
            return TestInvocationParser(Configuration()).parse(context, methodParser).second
        }

        private fun word(text: String) = TemplateToken.SimpleTemplateToken(text, setOf(TemplateToken.Type.Word))

        @Test
        fun `sentence render error carries the sentence line`() {
            val broken = TemplateToken.SimpleTemplateToken("missing", setOf(TemplateToken.Type.FieldValue))

            val errors = parse(listOf(TemplateSentence(listOf(word("a")), 3), TemplateSentence(listOf(broken), 8)))

            errors.shouldBeSingleton {
                it.type shouldBe "SentenceRender"
                it.line shouldBe 8
            }
        }

        @Test
        fun `value resolution error carries the line of the first sentence using the value`() {
            val use = TemplateToken.SimpleTemplateToken("first:", setOf(TemplateToken.Type.ParameterValue))

            val errors = parse(
                listOf(TemplateSentence(listOf(word("a")), 3), TemplateSentence(listOf(use), 9), TemplateSentence(listOf(use), 12)),
                mapOf("first" to parsedParameter)
            )

            errors.first { it.type == "ValueResolution" }.line shouldBe 9
        }

        @Test
        fun `value resolution error does not count a method value token with the same name as used`() {
            val method = TemplateToken.SimpleTemplateToken("first:", setOf(TemplateToken.Type.MethodValue))

            val errors = parse(listOf(TemplateSentence(listOf(method), 9)), mapOf("first" to parsedParameter))

            errors.single { it.type == "ValueResolution" }.line.shouldBeNull()
        }

        @Test
        fun `value resolution error omits the line when no sentence uses the value`() {
            val errors = parse(listOf(TemplateSentence(listOf(word("a")), 3)), mapOf("first" to parsedParameter))

            errors.single { it.type == "ValueResolution" }.line.shouldBeNull()
        }
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            ExpandableInvocationContextHolder.bindToCurrentThread(ExpandableInvocationContext())
        }

        @AfterAll
        @JvmStatic
        fun afterAll() {
            ExpandableInvocationContextHolder.clearFromThread()
        }
    }
}
