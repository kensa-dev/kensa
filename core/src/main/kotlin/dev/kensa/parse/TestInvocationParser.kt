package dev.kensa.parse

import dev.kensa.Configuration
import dev.kensa.KensaException
import dev.kensa.sentence.RenderedSentence
import dev.kensa.sentence.RenderedToken
import dev.kensa.sentence.TemplateSentence
import dev.kensa.sentence.TemplateToken
import dev.kensa.sentence.TemplateToken.ExpandableTemplateToken
import dev.kensa.sentence.TemplateToken.ExpandableValueTemplateToken
import dev.kensa.sentence.TemplateToken.TabularTemplateToken
import dev.kensa.sentence.TemplateToken.Type
import dev.kensa.state.TestInvocationContext
import dev.kensa.util.MemberFailures
import dev.kensa.util.NamedValue

internal class TestInvocationParser(private val configuration: Configuration) {

    private companion object {
        val PROPERTY_USES = setOf(Type.FieldValue)
        val PARAMETER_USES = setOf(Type.FieldValue, Type.ParameterValue)

        // Matches JUnit's default parameterized display name `[{index}] {arguments}`, capturing the arguments segment.
        val DISPLAY_NAME_ARGUMENTS = Regex("^\\[\\d+] (.*)$")
    }

    fun parse(testInvocationContext: TestInvocationContext, methodParser: MethodParser): Pair<ParsedInvocation, List<RenderError>> {
        val parsedMethod = try {
            methodParser.parse(testInvocationContext.method)
        } catch (e: KensaException) {
            throw e
        } catch (e: Exception) {
            throw KensaException("Unable to parse test method", e)
        }
        return render(parsedMethod, testInvocationContext)
    }

    private fun render(parsedMethod: ParsedMethod, testInvocationContext: TestInvocationContext): Pair<ParsedInvocation, List<RenderError>> {
        val errors = mutableListOf<RenderError>()

        val argumentLabels = argumentLabels(testInvocationContext.displayName, testInvocationContext.arguments.take(parsedMethod.parameters.descriptors.size))

        val namedParameterValues = runCatching {
            parsedMethod.parameters.descriptors
                .filterValues { !it.isParameterizedTestDescription }
                .map { (key, descriptor) ->
                    val value = descriptor.resolveValue(testInvocationContext.arguments)
                    NamedValue(key, labelledValue(value, descriptor, argumentLabels))
                }
        }.getOrElse { e ->
            val failing = parsedMethod.parameters.descriptors.entries.firstOrNull { (_, descriptor) ->
                !descriptor.isParameterizedTestDescription && runCatching { descriptor.resolveValue(testInvocationContext.arguments) }.isFailure
            }?.key
            errors += valueResolutionError(e, failing, parsedMethod.sentences, PARAMETER_USES)
            emptyList()
        }

        val highlightedParameterValues = runCatching {
            namedParameterValues
                .filter { namedValue: NamedValue ->
                    parsedMethod.parameters.descriptors[namedValue.name]?.isHighlight ?: false
                }
                .map { namedValue -> NamedValue(namedValue.name, configuration.renderers.renderValue(namedValue.value)) }
        }.getOrElse { e ->
            val failing = namedParameterValues.firstOrNull { namedValue ->
                parsedMethod.parameters.descriptors[namedValue.name]?.isHighlight == true &&
                    runCatching { configuration.renderers.renderValue(namedValue.value) }.isFailure
            }?.name
            errors += valueResolutionError(e, failing, parsedMethod.sentences, PARAMETER_USES)
            emptyList()
        }

        val memberFailures = MemberFailureCollector(errors)

        val highlightedPropertyVals = runCatching {
            memberFailures.collecting(null) { highlightedPropertyValues(parsedMethod.properties, testInvocationContext.instance) }
        }.getOrElse { e ->
            val failing = parsedMethod.properties.values.firstOrNull { descriptor ->
                descriptor.isHighlight && runCatching { configuration.renderers.renderValue(descriptor.resolveValue(testInvocationContext.instance)) }.isFailure
            }?.name
            errors += valueResolutionError(e, failing, parsedMethod.sentences, PROPERTY_USES)
            emptySet()
        }

        val highlightedFixtureVals = runCatching {
            testInvocationContext.fixturesAndOutputs.fixtures.highlightedValues()
        }.getOrElse { e ->
            errors += RenderError("ValueResolution", e.message ?: e.javaClass.name)
            emptySet()
        }

        val highlightedOutputVals = runCatching {
            testInvocationContext.fixturesAndOutputs.outputs.highlightedValues()
        }.getOrElse { e ->
            errors += RenderError("ValueResolution", e.message ?: e.javaClass.name)
            emptySet()
        }

        val highlightedValues = LinkedHashSet<NamedValue>()
            .plus(highlightedPropertyVals)
            .plus(highlightedParameterValues)
            .plus(highlightedFixtureVals)
            .plus(highlightedOutputVals)

        val tokenFactory = runCatching {
            TokenRenderer(
                testInvocationContext.instance,
                testInvocationContext.arguments,
                configuration.renderers,
                FixtureAndOutputAccessor(testInvocationContext.fixturesAndOutputs),
                parsedMethod.parameters.descriptors,
                parsedMethod.properties,
                parsedMethod.methods,
                highlightedValues
            )
        }.getOrElse { e ->
            errors += RenderError("SentenceRender", e.message ?: e.javaClass.name)
            null
        }

        // Render sentences
        val sentences = if (tokenFactory != null) {
            renderSentences(parsedMethod.sentences, tokenFactory, errors, memberFailures)
        } else {
            listOf(RenderedSentence(listOf(RenderedToken.ErrorToken("⚠ render error")), 0))
        }

        // Resolve parameterized test description
        val parameterizedTestDescription = runCatching {
            memberFailures.collecting(null) {
                parsedMethod.parameters.descriptors.values.find { it.isParameterizedTestDescription }
                    ?.resolveValue(testInvocationContext.arguments, null)?.let { configuration.renderers.renderValue(it) }
            }
        }.getOrElse { e ->
            errors += RenderError("ValueResolution", e.message ?: e.javaClass.name)
            null
        }

        val parsedInvocation = ParsedInvocation(
            parsedMethod.indexInSource,
            parsedMethod.name,
            namedParameterValues,
            sentences,
            highlightedValues,
            parameterizedTestDescription
        )

        return parsedInvocation to errors
    }

    // JUnit's parameterized display name (default `[{index}] {arguments}`) carries the `Named.of("label", value)`
    // label for each argument, but the invocation arguments are already unwrapped to the raw payload. For opaque
    // payloads (lambdas/builders with a default `Object.toString()`) the raw value renders as noise, so fall back to
    // the label parsed positionally from the display name when one is available.
    private fun argumentLabels(displayName: String, arguments: List<Any?>): List<String>? =
        DISPLAY_NAME_ARGUMENTS.matchEntire(displayName)?.groupValues?.get(1)
            ?.takeIf { arguments.isNotEmpty() }
            ?.let { splitArguments(it, arguments) }

    private fun splitArguments(text: String, arguments: List<Any?>): List<String>? {
        if (arguments.size == 1) return listOf(text)
        val value = arguments.first()
        val knownEnds = listOf("\"$value\"", "'$value'", "$value").filter { text.startsWith("$it, ") }.map { it.length }
        val separatorEnds = generateSequence(text.indexOf(", ")) { text.indexOf(", ", it + 1) }.takeWhile { it >= 0 }
        return (knownEnds.asSequence() + separatorEnds).distinct().firstNotNullOfOrNull { end ->
            splitArguments(text.substring(end + 2), arguments.drop(1))?.let { listOf(text.substring(0, end)) + it }
        }
    }

    private fun labelledValue(value: Any?, descriptor: ElementDescriptor, labels: List<String>?): Any? {
        if (value == null || labels == null || descriptor !is ElementDescriptor.ParameterElementDescriptor) return value
        val label = labels.getOrNull(descriptor.index) ?: return value
        if (configuration.renderers.hasValueRendererFor(value::class)) return value
        return if (value.isOpaque() && label != value.toString()) label else value
    }

    // Opaque = a value that renders as noise: it relies on the default `Object.toString()` (`Type@hash`) and is not a
    // collection or array (those are rendered specially by the renderers and must not be replaced by a display label).
    // A registered value renderer is explicit evidence the value is not noise, so it is checked before opacity.
    private fun Any.isOpaque(): Boolean =
        this !is Collection<*> && !javaClass.isArray &&
            toString() == "${javaClass.name}@${Integer.toHexString(System.identityHashCode(this))}"

    private fun valueResolutionError(e: Throwable, valueName: String?, sentences: List<TemplateSentence>, uses: Set<Type>) =
        RenderError(
            "ValueResolution",
            e.message ?: e.javaClass.name,
            valueName?.let { name -> sentences.firstOrNull { sentence -> sentence.tokens.any { it.refersTo(name, uses) } }?.lineNumber }
        )

    private fun TemplateToken.refersTo(name: String, uses: Set<Type>): Boolean = when (this) {
        is ExpandableTemplateToken -> parameterTokens.any { it.refersTo(name, uses) }
        is ExpandableValueTemplateToken -> parameterTokens.any { it.refersTo(name, uses) }
        is TabularTemplateToken -> parameterTokens.any { it.refersTo(name, uses) }
        else -> uses.any(::hasType) && template.substringBefore(':') == name
    }

    private fun renderSentences(
        source: List<TemplateSentence>,
        renderer: TokenRenderer,
        errors: MutableList<RenderError>,
        memberFailures: MemberFailureCollector
    ): List<RenderedSentence> =
        source.map { sentence ->
            runCatching { memberFailures.collecting(sentence.lineNumber) { RenderedSentence(renderer.render(sentence.tokens), sentence.lineNumber) } }
                .getOrElse { e ->
                    errors += RenderError("SentenceRender", e.message ?: e.javaClass.name, sentence.lineNumber)
                    RenderedSentence(listOf(RenderedToken.ErrorToken("Could not render sentence: ${e.message}")), sentence.lineNumber)
                }
        }

    private fun highlightedPropertyValues(fields: Map<String, ElementDescriptor>, testInstance: Any) = fields.values
        .filter(ElementDescriptor::isHighlight)
        .map { NamedValue(highlightOrFieldNameFor(it), configuration.renderers.renderValue(it.resolveValue(testInstance))) }
        .toSet()

    private fun highlightOrFieldNameFor(accessor: ElementDescriptor): String =
        accessor.takeIf { it.isHighlight }?.run {
            highlight?.value?.run { ifEmpty { accessor.name } }
        } ?: accessor.name
}

private class MemberFailureCollector(private val errors: MutableList<RenderError>) {
    private val indexByMessage = mutableMapOf<String, Int>()

    fun <T> collecting(line: Int?, block: () -> T): T =
        MemberFailures.reportTo({ member, cause -> record(member, cause, line) }, block)

    private fun record(member: String, cause: Throwable, line: Int?) {
        val message = "Could not resolve '$member': ${cause.message ?: cause.javaClass.name}"
        val index = indexByMessage[message]
        when {
            index == null -> {
                indexByMessage[message] = errors.size
                errors += RenderError("ValueResolution", message, line)
            }
            errors[index].line == null && line != null -> errors[index] = errors[index].copy(line = line)
        }
    }
}
