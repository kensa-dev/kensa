package dev.kensa.parse

import dev.kensa.Configuration
import dev.kensa.context.ExpandableInvocationContext
import dev.kensa.context.ExpandableInvocationContextHolder
import dev.kensa.context.RenderedValueInvocationContext
import dev.kensa.context.RenderedValueInvocationContextHolder
import dev.kensa.example.KotlinWithThrowingHighlightInASentence
import dev.kensa.example.KotlinWithThrowingHighlightInNoSentence
import dev.kensa.example.KotlinWithThrowingHint
import dev.kensa.example.KotlinWithThrowingMembers
import dev.kensa.example.KotlinWithUnrenderableParameter
import dev.kensa.example.KotlinWithUnrenderableProperty
import dev.kensa.example.Order
import dev.kensa.example.Unrenderable
import dev.kensa.fixture.Fixtures
import dev.kensa.outputs.CapturedOutputs
import dev.kensa.parse.kotlin.KotlinParserDelegate
import dev.kensa.state.TestInvocationContext
import dev.kensa.util.MemberFailures
import dev.kensa.util.allProperties
import dev.kensa.util.resolvePath
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class ThrowingMembersRenderTest {

    private class Result(val invocation: ParsedInvocation, val errors: List<RenderError>) {
        fun lineOf(index: Int) = invocation.sentences[index].lineNumber
        fun words(index: Int) = invocation.sentences[index].tokens.map { it.value }.filter { it.isNotBlank() }
        fun allWords() = invocation.sentences.indices.map(::words)
        fun valueResolutionErrors() = errors.filter { it.type == "ValueResolution" }
        fun valueResolutionLines() = valueResolutionErrors().map { it.line }
    }

    @BeforeEach
    fun bind() {
        ExpandableInvocationContextHolder.bindToCurrentThread(ExpandableInvocationContext())
        RenderedValueInvocationContextHolder.bindToCurrentThread(RenderedValueInvocationContext())
    }

    @AfterEach
    fun unbind() {
        ExpandableInvocationContextHolder.clearFromThread()
        RenderedValueInvocationContextHolder.clearFromThread()
    }

    private fun kotlinParser(configuration: Configuration, methodName: String) = MethodParser(
        ParserCache(),
        configuration,
        CompositeParserDelegate(
            configuration.sourceCode,
            listOf(KotlinParserDelegate({ it.simpleIdentifier().text == methodName }, configuration.antlrErrorListenerDisabled, configuration.antlrPredicationMode, configuration.sourceCode))
        )
    )

    private fun render(instance: Any, methodName: String, vararg arguments: Any?): Result {
        val configuration = Configuration().apply {
            sourceLocations = listOf(Path("src/example/kotlin"))
            renderers.addValueRenderer(Unrenderable::class) { throw IllegalStateException("cannot render") }
        }
        val parser = kotlinParser(configuration, methodName)
        val method = instance::class.java.declaredMethods.single { it.name == methodName && it.parameterCount == arguments.size }
        val context = TestInvocationContext(
            instance = instance,
            method = method,
            arguments = arrayOf(*arguments),
            displayName = methodName,
            startTimeMs = 0L,
            fixtures = Fixtures(),
            capturedOutputs = CapturedOutputs()
        )
        val (invocation, errors) = TestInvocationParser(configuration).parse(context, parser)
        return Result(invocation, errors)
    }

    @Test
    fun `a throwing property getter renders null and the rest of the test renders`() {
        val result = render(KotlinWithThrowingMembers(), "brokenPropertyInTheMiddle")

        result.allWords().map { it.last() } shouldBe listOf("fine", "null", "fine")
    }

    @Test
    fun `a throwing property getter is a render error naming the member and the cause on its sentence line`() {
        val result = render(KotlinWithThrowingMembers(), "brokenPropertyInTheMiddle")

        result.errors shouldContainExactly listOf(RenderError("ValueResolution", "Could not resolve 'brokenProperty': property is broken", result.lineOf(1)))
    }

    @Test
    fun `a throwing property getter with no message reports the exception class name`() {
        val result = render(KotlinWithThrowingMembers(), "brokenPropertyWithoutMessage")

        result.errors shouldContainExactly listOf(
            RenderError("ValueResolution", "Could not resolve 'brokenWithoutMessage': java.lang.IllegalStateException", result.lineOf(0))
        )
    }

    @Test
    fun `a getter throwing a wrapped target exception reports the innermost one`() {
        val result = render(KotlinWithThrowingMembers(), "brokenPropertyWithNestedWrapper")

        result.errors shouldContainExactly listOf(
            RenderError("ValueResolution", "Could not resolve 'brokenWithNestedWrapper': wrapped is broken", result.lineOf(0))
        )
    }

    @Test
    fun `a getter throwing no such method is reported because the member threw it`() {
        val result = render(KotlinWithThrowingMembers(), "brokenPropertyThrowingNoSuchMethod")

        result.errors shouldContainExactly listOf(
            RenderError("ValueResolution", "Could not resolve 'brokenWithMissingMethod': not a real method", result.lineOf(0))
        )
    }

    @Test
    fun `a throwing member on a path renders null and is a render error naming the segment`() {
        val result = render(KotlinWithThrowingMembers(), "brokenMemberOnAPath")

        result.allWords().map { it.last() } shouldBe listOf("fine", "null", "GBP")
        result.errors shouldContainExactly listOf(RenderError("ValueResolution", "Could not resolve 'total': total is unavailable", result.lineOf(1)))
    }

    @Test
    fun `a throwing member on a parameter path renders null and is a render error naming the segment`() {
        val result = render(KotlinWithThrowingMembers(), "brokenMemberOnAParameterPath", Order())

        result.allWords().map { it.last() } shouldBe listOf("fine", "null", "GBP")
        result.errors shouldContainExactly listOf(RenderError("ValueResolution", "Could not resolve 'total': total is unavailable", result.lineOf(1)))
    }

    @Test
    fun `a throwing highlighted property used in a sentence renders null`() {
        val result = render(KotlinWithThrowingHighlightInASentence(), "highlightedBrokenUsedInASentence")

        result.allWords().map { it.last() } shouldBe listOf("fine", "null")
    }

    @Test
    fun `a throwing highlighted property used in a sentence is one error with the sentence line`() {
        val result = render(KotlinWithThrowingHighlightInASentence(), "highlightedBrokenUsedInASentence")

        result.errors shouldContainExactly listOf(RenderError("ValueResolution", "Could not resolve 'highlightedBroken': highlight is broken", result.lineOf(1)))
    }

    @Test
    fun `a throwing highlighted property used in no sentence is one error with no line`() {
        val result = render(KotlinWithThrowingHighlightInNoSentence(), "highlightedBrokenUsedInNoSentence")

        result.allWords().map { it.last() } shouldBe listOf("fine")
        result.errors shouldContainExactly
            listOf(RenderError("ValueResolution", "Could not resolve 'unusedHighlightedBroken': unused highlight is broken", null))
    }

    @Test
    fun `the same throwing getter in two sentences is one error on the first line`() {
        val result = render(KotlinWithThrowingMembers(), "sameBrokenPropertyInTwoSentences")

        result.allWords().map { it.last() } shouldBe listOf("fine", "null", "null")
        result.errors shouldContainExactly listOf(RenderError("ValueResolution", "Could not resolve 'brokenProperty': property is broken", result.lineOf(1)))
    }

    @Test
    fun `a throwing lambda valued property renders null and is a render error`() {
        val result = render(KotlinWithThrowingMembers(), "brokenLambdaInTheMiddle")

        result.allWords().map { it.last() } shouldBe listOf("fine", "null", "fine")
        result.errors shouldContainExactly listOf(RenderError("ValueResolution", "Could not resolve 'brokenLambda': lambda is broken", result.lineOf(1)))
    }

    @Test
    fun `a throwing supplier valued property renders null and is a render error`() {
        val result = render(KotlinWithThrowingMembers(), "brokenSupplierInTheMiddle")

        result.allWords().map { it.last() } shouldBe listOf("fine", "null", "fine")
        result.errors shouldContainExactly listOf(RenderError("ValueResolution", "Could not resolve 'brokenSupplier': supplier is broken", result.lineOf(1)))
    }

    @Test
    fun `a hinted property whose hint member throws falls back to the property name and is a render error`() {
        val result = render(KotlinWithThrowingHint(), "hintedFieldInTheMiddle")

        result.words(0).contains("hintedField") shouldBe true
        result.errors shouldContainExactly listOf(RenderError("ValueResolution", "Could not resolve 'path': hint is broken", result.lineOf(0)))
    }

    @Test
    fun `an unset lateinit property renders null and is not a render error`() {
        val result = render(KotlinWithThrowingMembers(), "unsetLateinitInTheMiddle")

        result.allWords().map { it.last() } shouldBe listOf("fine", "null", "null", "fine")
        result.errors.shouldBeEmpty()
    }

    @Test
    fun `a member that does not exist on a path is not a render error`() {
        MemberFailures.reportTo({ _, _ -> error("unexpected report") }) {
            resolvePath(Order(), "doesNotExist") shouldBe null
        }
    }

    @Test
    fun `a throwing member resolved after the parse adds no error`() {
        val instance = KotlinWithThrowingMembers()
        val result = render(instance, "brokenPropertyInTheMiddle")
        val errorsAfterParse = result.errors.toList()

        ElementDescriptor.forProperty(KotlinWithThrowingMembers::class.java.allProperties.single { it.name == "brokenWithoutMessage" }).resolveValue(instance)

        result.errors shouldBe errorsAfterParse
    }

    @Test
    fun `a throwing rendered value function with a path renders null and is a render error`() {
        val result = render(KotlinWithThrowingMembers(), "brokenFunctionWithAPath")

        result.allWords().map { it.last() } shouldBe listOf("fine", "null", "fine")
        result.invocation.sentences[1].tokens.any { "tk-mv" in it.cssClasses } shouldBe true
        result.errors shouldContainExactly listOf(RenderError("ValueResolution", "Could not resolve 'brokenFunction': function is broken", result.lineOf(1)))
    }

    @Test
    fun `a lambda reading an unset lateinit property renders null and is not a render error`() {
        val result = render(KotlinWithThrowingMembers(), "lambdaReadingUnsetLateinit")

        result.allWords().map { it.last() } shouldBe listOf("fine", "null", "fine")
        result.errors.shouldBeEmpty()
    }

    @Nested
    inner class UnrenderableParameter {

        private fun render(method: String) = render(KotlinWithUnrenderableParameter(), method, Unrenderable())

        @Test
        fun `reports the line of its sentence`() {
            val result = render("usedInSecondSentence")

            result.valueResolutionErrors() shouldContainExactly listOf(RenderError("ValueResolution", "cannot render", result.lineOf(1)))
        }

        @Test
        fun `reports the first of several sentences`() {
            val result = render("usedInTwoSentences")

            result.valueResolutionLines() shouldBe listOf(result.lineOf(1))
        }

        @Test
        fun `reports the sentence that uses it through a path`() {
            val result = render("usedWithAPath")

            result.valueResolutionLines() shouldBe listOf(result.lineOf(1))
        }

        @Test
        fun `reports the sentence that passes it to an expandable sentence`() {
            val result = render("usedAsExpandableArgument")

            result.valueResolutionLines() shouldBe listOf(result.lineOf(1))
        }

        @Test
        fun `reports no line when no sentence uses it`() {
            render("usedInNoSentence").valueResolutionLines() shouldBe listOf(null)
        }

        @Test
        fun `ignores a string literal that looks like its name`() {
            val result = render("nameAppearsAsLiteralBeforeUse")

            result.valueResolutionLines() shouldBe listOf(result.lineOf(2))
        }
    }

    @Nested
    inner class UnrenderableProperty {

        private fun render(method: String, vararg arguments: Any?) = render(KotlinWithUnrenderableProperty(), method, *arguments)

        @Test
        fun `reports the line of its sentence`() {
            val result = render("usedInSecondSentence")

            result.valueResolutionErrors() shouldContainExactly listOf(RenderError("ValueResolution", "cannot render", result.lineOf(1)))
        }

        @Test
        fun `reports the first of several sentences`() {
            val result = render("usedInTwoSentences")

            result.valueResolutionLines() shouldBe listOf(result.lineOf(1))
        }

        @Test
        fun `reports the sentence that uses it through a path`() {
            val result = render("usedWithAPath")

            result.valueResolutionLines() shouldBe listOf(result.lineOf(1))
        }

        @Test
        fun `reports no line when no sentence uses it`() {
            render("usedInNoSentence").valueResolutionLines() shouldBe listOf(null)
        }

        @Test
        fun `ignores a string literal that looks like its name`() {
            val result = render("nameAppearsAsLiteralBeforeUse")

            result.valueResolutionLines() shouldBe listOf(result.lineOf(2))
        }

        @Test
        fun `ignores a parameter of the same name`() {
            render("shadowedByAParameter", "healthy").valueResolutionLines() shouldBe listOf(null)
        }
    }
}
