package dev.kensa.state

import dev.kensa.KensaException
import dev.kensa.context.TestContext
import dev.kensa.parse.MethodParser
import dev.kensa.parse.ParseError
import dev.kensa.parse.ParsedInvocation
import dev.kensa.parse.TestInvocationParser
import dev.kensa.render.diagram.ComponentDiagramFactory
import dev.kensa.render.diagram.SequenceDiagramFactory
import dev.kensa.sentence.RenderedSentence
import dev.kensa.sentence.RenderedToken.RenderedValueToken
import kotlin.time.Duration

internal class TestInvocationFactory(
    private val testInvocationParser: TestInvocationParser,
    private val parser: MethodParser,
    private val sequenceDiagramFactory: SequenceDiagramFactory,
    private val componentDiagramFactory: ComponentDiagramFactory
) {

    fun create(startTimeMs: Long, elapsedTime: Duration, testContext: TestContext, testInvocationContext: TestInvocationContext, throwable: Throwable?, displayName: String): Pair<TestInvocation, List<ParseError>> {
        val invocationParse = attempt { testInvocationParser.parse(testInvocationContext, parser) }
        val methodParse = attempt { parser.parse(testInvocationContext.method).parseErrors }
        val (parsedInvocation, renderErrors) = invocationParse.getOrElse { e ->
            parseFailedInvocation(testInvocationContext, e as? KensaException ?: KensaException("Unexpected error during parsing", e)) to emptyList()
        }
        val unparsable = invocationParse.exceptionOrNull() ?: methodParse.exceptionOrNull()
        val parseErrors = methodParse.getOrDefault(emptyList()) +
                listOfNotNull(unparsable?.let { ParseError(-1, "Kensa was unable to parse this test: ${it.message ?: it.javaClass.name}") })
        val invocation = TestInvocation(
            startTimeMs,
            elapsedTime,
            displayName,
            throwable,
            sequenceDiagramFactory.create(testContext.interactions),
            componentDiagramFactory.create(testContext.interactions.entrySet()),
            parsedInvocation,
            testContext.interactions,
            testContext.outputs,
            testContext.fixtures,
            testContext.attachments,
            renderErrors + testContext.renderErrors,
        )
        return invocation to parseErrors
    }

    private inline fun <T> attempt(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: Exception) {
            Result.failure(e)
        }

    private fun parseFailedInvocation(testInvocationContext: TestInvocationContext, e: Exception): ParsedInvocation {
        val method = testInvocationContext.method
        val errorDetail = generateSequence(e as Throwable?) { it.cause }.joinToString("\nCaused by: ") { it.message ?: it.javaClass.name }
        val sentences = buildList {
            add(sentence("Kensa was unable to parse this test. This usually means the test contains syntax that the parser does not yet handle."))
            add(sentence("Please copy the details below (together with some example code) and report them at https://github.com/kensa-dev/kensa/issues so we can fix it."))
            add(sentence("--- Error ---"))
            add(sentence(errorDetail))
            add(sentence("--- End ---"))
        }
        return ParsedInvocation(0, method.name, emptyList(), sentences, emptySet(), null)
    }

    private fun sentence(text: String) = RenderedSentence(listOf(RenderedValueToken(text, emptySet())), 0)
}