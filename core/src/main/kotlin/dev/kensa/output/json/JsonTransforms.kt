
package dev.kensa.output.json

import com.eclipsesource.json.Json
import com.eclipsesource.json.JsonArray
import com.eclipsesource.json.JsonValue
import com.eclipsesource.json.WriterConfig.MINIMAL
import dev.kensa.KensaException
import dev.kensa.context.OrgFlowSpec
import dev.kensa.context.TestContainer
import dev.kensa.fixture.FixtureSpec
import dev.kensa.render.Renderers
import dev.kensa.sentence.RenderedSentence
import dev.kensa.sentence.RenderedToken
import dev.kensa.state.Inbound
import dev.kensa.state.SeamDefinition
import dev.kensa.state.TestInvocation
import dev.kensa.state.TestMethodContainer
import dev.kensa.state.hasErrors
import dev.kensa.util.Attributes
import dev.kensa.util.KensaMap
import dev.kensa.util.NamedValue
import dev.kensa.util.format
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.time.Duration
import com.eclipsesource.json.Json.`object` as jsonObject

internal object JsonTransforms {

    data class CustomTabContent(
        val tabId: String,
        val label: String,
        val file: String? = null,
        val mediaType: String? = null,
        val sourceId: String? = null,
        val identifier: String? = null,
        val entries: Int? = null,
        val records: String? = null,
        val visibility: String? = null
    )

    fun toJsonWith(
        renderers: Renderers,
        customTabs: (TestMethodContainer, TestInvocation, Int) -> List<CustomTabContent> = { _, _, _ -> emptyList() }
    ): (TestContainer) -> JsonValue = { container: TestContainer ->
        jsonObject()
            .add("testClass", container.testClass.name)
            .add("displayName", container.displayName)
            .add("state", container.state.description)
            .add("notes", container.notes)
            .add("packageName", container.testClass.packageName)
            .add("issues", asJsonArray(container.issues))
            .add("epics", asJsonArray(container.epics))
            .add("tags", asJsonArray(container.tags))
            .add("tests", asJsonArray(container.orderedMethodContainers) { testMethodContainer: TestMethodContainer ->
                var totalElapsed: Duration = Duration.ZERO


                val invocations = Json.array().apply {
                    testMethodContainer.invocations.forEachIndexed { idx, i ->
                        totalElapsed += i.elapsed

                        val invocationJson = jsonObject()
                            .add("elapsedTime", i.elapsed.format())
                            .add("highlights", asJsonArray(i.highlightedValues, nvValueAsJson(renderers)))
                            .add("sentences", asJsonArray(i.sentences, sentenceAsJson()))
                            .add("parameters", asJsonArray(i.parameters, nvAsJson(renderers)))
                            .add("parameterKinds", parameterKindsAsJson(i.parameters))
                            .add("capturedInteractions", capturedInteractionsAsJson(i.interactions, renderers))
                            .add("capturedOutputs", asJsonArray(i.outputNamesAndValues, nvAsJson(renderers)))
                            .add("fixtures", asJsonArray(i.fixturesNamesAndValues, nvAsJson(renderers)))
                            .add("fixtureSpecs", asJsonArray(i.fixtures.specs(), fixtureSpecAsJson()))
                            .add("sequenceDiagram", i.sequenceDiagram?.toString())
                            .add("componentDiagram", i.componentDiagram?.toString())
                            .add("state", i.state.description)
                            .add("executionException", executionExceptionFrom(i))
                            .add("displayName", i.parameterizedTestDescription ?: i.displayName)

                        i.renderErrors.takeIf { it.isNotEmpty() }?.let { errors ->
                            invocationJson.add("renderErrors", asJsonArray(errors) { e ->
                                jsonObject().add("type", e.type).add("message", e.message).apply { e.line?.let { add("line", it) } }
                            })
                        }

                        val tabs = customTabs(testMethodContainer, i, idx)
                        if (tabs.isNotEmpty()) {
                            invocationJson.add("customTabContents", asJsonArray(tabs, customTabContentAsJson()))
                        }

                        add(invocationJson)
                    }
                }

                val methodJson = jsonObject()
                    .add("elapsedTime", totalElapsed.format())
                    .add("testMethod", testMethodContainer.method.name)
                    .add("displayName", testMethodContainer.displayName)
                    .add("issues", asJsonArray(testMethodContainer.issues))
                    .add("epics", asJsonArray(testMethodContainer.epics))
                    .add("tags", asJsonArray(testMethodContainer.tags))
                    .add("state", testMethodContainer.state.description)
                    .add("autoOpenTab", testMethodContainer.autoOpenTab.name)
                    .add("invocations", invocations)
                    .apply {
                        testMethodContainer.method.declaringClass.takeIf { it != container.testClass }?.let { add("declaringClass", it.name) }
                    }

                testMethodContainer.parseErrors.takeIf { it.isNotEmpty() }?.let { errors ->
                    methodJson.add("parseErrors", asJsonArray(errors) { e ->
                        jsonObject().add("line", e.lineNumber).add("message", e.message).apply {
                            e.column?.let { add("column", it) }
                            e.detail?.let { add("detail", it) }
                        }
                    })
                }

                testMethodContainer.orgFlow?.let { methodJson.add("orgFlow", orgFlowAsJson(it)) }

                methodJson
            })
    }

    private fun customTabContentAsJson(): (CustomTabContent) -> JsonValue = { t ->
        jsonObject()
            .add("tabId", t.tabId)
            .add("label", t.label)
            .apply {
                t.file?.let { add("file", it) }
                t.mediaType?.let { add("mediaType", it) }
                t.sourceId?.let { add("sourceId", it) }
                t.identifier?.let { add("identifier", it) }
                t.entries?.let { add("entries", it) }
                t.records?.let { add("records", it) }
                t.visibility?.let { add("visibility", it) }
            }
    }

    private fun fixtureSpecAsJson(): (FixtureSpec) -> JsonValue = { spec ->
        jsonObject()
            .add("key", spec.key)
            .add("parents", asJsonArray(spec.parents))
    }

    private fun orgFlowAsJson(spec: OrgFlowSpec): JsonValue =
        jsonObject()
            .add("category", spec.category)
            .add("name", spec.flowName)
            .add("attributes", attributesAsJson(spec.attributes))

    private fun attributesAsJson(attributes: Map<String, String>): JsonValue =
        attributes.entries.sortedBy { it.key }
            .fold(jsonObject()) { obj, (k, v) -> obj.add(k, v) }

    fun <T, R, V> ((T) -> R).andThen(other: (R) -> V): ((T) -> V) = { other(this(it)) }

    fun toIndexJson(id: String): (TestContainer) -> JsonValue = { container: TestContainer ->
        val classJson = jsonObject()
            .add("id", id)
            .add("testClass", container.testClass.name)
            .add("issues", asJsonArray(container.issues))
            .add("epics", asJsonArray(container.epics))
            .add("tags", asJsonArray(container.tags))
            .add("displayName", container.displayName)
            .add("state", container.state.description)
            .add("children", asJsonArray(container.orderedMethodContainers) { invocation: TestMethodContainer ->
                val childIndexJson = jsonObject()
                    .add("id", "$id:${invocation.method.name}")
                    .add("testMethod", invocation.method.name)
                    .add("issues", asJsonArray(invocation.issues))
                    .add("epics", asJsonArray(invocation.epics))
                    .add("tags", asJsonArray(invocation.tags))
                    .add("displayName", invocation.displayName)
                    .add("state", invocation.state.description)
                if (invocation.invocations.isNotEmpty()) {
                    childIndexJson.add("timing", Json.array().apply {
                        invocation.invocations.forEach { i ->
                            add(Json.array().add(i.startTimeMs).add(i.elapsed.inWholeMilliseconds))
                        }
                    })
                }
                IndexMetrics.interactionCount(invocation).takeIf { it > 0 }?.let { childIndexJson.add("interactions", it) }
                IndexMetrics.participantCounts(invocation).takeIf { it.isNotEmpty() }?.let { counts ->
                    childIndexJson.add("participants", jsonObject().apply { counts.forEach { (name, n) -> add(name, n) } })
                }
                IndexMetrics.assertionCount(invocation).takeIf { it > 0 }?.let { childIndexJson.add("assertions", it) }
                IndexMetrics.expandableCount(invocation).takeIf { it > 0 }?.let { childIndexJson.add("expandables", it) }
                if (invocation.hasErrors) childIndexJson.add("hasErrors", true)
                childIndexJson
            })
        if (container.orderedMethodContainers.any { it.hasErrors }) classJson.add("hasErrors", true)
        classJson
    }

    fun toJsonString(): (JsonValue) -> String = { jv: JsonValue ->
        try {
            StringWriter().let {
                jv.writeTo(it, MINIMAL)
                it.toString()
            }
        } catch (e: IOException) {
            throw KensaException("Unable to write Json string", e)
        }
    }

    private fun sentenceAsJson(): (RenderedSentence) -> JsonValue = { sentence: RenderedSentence ->
        jsonObject().apply {
            add("lineNumber", sentence.lineNumber)
            add("tokens", asJsonArray(sentence.tokens) { token: RenderedToken ->
                jsonObject().apply {
                    add("types", asJsonArray(token.cssClasses))
                    add("value", token.value)
                    token.hint?.let { add("hint", it) }

                    when (token) {
                        is RenderedToken.RenderedExpandableTabularToken -> {
                            add("parameterTokens", asJsonArray(token.parameterTokens) { t -> baseTokenJson(t) })
                            add(
                                "tokens", Json.array().add(
                                    jsonObject().apply {
                                        add("type", "table")
                                        if (token.headers.isNotEmpty()) {
                                            add("headers", asJsonArray(token.headers))
                                        }
                                        add("rows", asJsonArray(token.rows) { row ->
                                            asJsonArray(row) { cell -> baseTokenJson(cell) }
                                        })
                                    }
                                ))
                        }

                        is RenderedToken.RenderedExpandableToken -> {
                            add("parameterTokens", asJsonArray(token.parameterTokens) { t -> baseTokenJson(t) })
                            add("tokens", asJsonArray(token.expandableTokens) { tokens ->
                                asJsonArray(tokens) { t -> baseTokenJson(t) }
                            })
                        }

                        is RenderedToken.ErrorToken -> {
                            add("tokens", Json.array().add(
                                jsonObject()
                                    .add("type", "error")
                                    .add("text", "⚠ parse error")
                                    .add("hint", token.message)
                            ))
                        }

                        else -> {}
                    }
                }
            })
        }
    }

    private fun baseTokenJson(token: RenderedToken) = jsonObject().apply {
        add("types", asJsonArray(token.cssClasses))
        add("value", token.value)
        token.hint?.let { add("hint", it) }
    }

    private fun asJsonArray(collection: Collection<String>) = asJsonArray(collection) { string: String -> Json.value(string) }

    private fun <T> asJsonArray(collection: Collection<T>, transformer: (T) -> JsonValue?): JsonArray = Json.array().apply {
        collection.mapNotNull(transformer)
            .forEach { add(it) }
    }

    private fun <T> asJsonArray(sequence: Sequence<T>, transformer: (T) -> JsonValue?): JsonArray = Json.array().apply {
        sequence.mapNotNull(transformer)
            .forEach { add(it) }
    }

    fun capturedInteractionsAsJson(entries: Collection<KensaMap.Entry>, renderers: Renderers): JsonArray =
        asJsonArray(entries.filter { it.isRenderedInteraction() }, interactionEntryAsJson(renderers))

    private fun interactionEntryAsJson(renderers: Renderers): (KensaMap.Entry) -> JsonValue? = { entry ->
        entry.takeIf { it.isRenderedInteraction() }?.let {
            val implicitId = it.attributes.get<String>(Attributes.Key.InteractionId) ?: it.key.hashCode().toString()

            val match = interactionKeyPattern.matchEntire(it.key)
            val from = match?.groupValues?.getOrNull(2)?.trim()
            val to = match?.groupValues?.getOrNull(3)?.trim()

            val seam = it.attributes.get<SeamDefinition>(Attributes.Key.Seam)

            val obj = jsonObject()
                .add("id", implicitId)
                .add("name", it.key)
                .add("from", from)
                .add("to", to)
                .add("rendered", renderedInteractionAsJson(it.value!!, it.attributes, renderers))
                .add("attributes", asJsonArray(it.attributes, entryAsJson(renderers)))
            seam?.let { s -> obj.add("seam", seamAsJson(s)) }
            obj
        }
    }

    private fun seamAsJson(seam: SeamDefinition): JsonValue =
        jsonObject()
            .add("id", seam.id)
            .add("name", seam.name)
            .add("owner", seam.owner.asString())
            .add("direction", if (seam is Inbound) "inbound" else "outbound")
            .add("correlationFixtures", asJsonArray(seam.correlationFixtures))

    private fun renderedInteractionAsJson(value: Any, attributes: Attributes, renderers: Renderers): JsonValue =
        jsonObject()
            .add("values", renderedInteractionValuesAsJson(value, attributes, renderers))
            .add("attributes", renderedInteractionAttributesAsJson(value, attributes, renderers))

    private fun renderedInteractionValuesAsJson(value: Any, attributes: Attributes, renderers: Renderers): JsonArray =
        renderers.renderInteraction(value, attributes).fold(Json.array()) { parent, ri ->
            parent.add(
                jsonObject().add("name", ri.name)
                    .add("value", ri.value)
                    .add("language", ri.language.value)
            )
        }

    private fun renderedInteractionAttributesAsJson(value: Any, attributes: Attributes, renderers: Renderers): JsonArray =
        renderers.renderInteractionAttributes(value, attributes).fold(Json.array()) { parent, ra ->
            parent.add(
                jsonObject().add("name", ra.name)
                    .add("attributes", ra.attributes.fold(Json.array()) { array, nv ->
                        array.add(nv.asJson(renderers))
                    })
            )
        }

    private fun parameterKindsAsJson(parameters: Collection<NamedValue>) =
        parameters.fold(jsonObject()) { obj, nv -> obj.add(nv.name, nv.value.kind()) }

    private fun Any?.kind(): String = when (this) {
        null -> "null"
        is Number -> "number"
        is Boolean -> "boolean"
        is CharSequence, is Char -> "string"
        else -> "other"
    }

    private fun nvValueAsJson(renderers: Renderers) = { nv: NamedValue -> Json.value(renderers.renderValue(nv.value)) }

    private fun NamedValue.asJson(renderers: Renderers) = jsonObject().add(name, renderers.renderValue(value))
    private fun nvAsJson(renderers: Renderers) = { nv: NamedValue -> jsonObject().add(nv.name, renderers.renderValue(nv.value)) }

    private fun entryAsJson(renderers: Renderers) = { e: Map.Entry<String, *> -> jsonObject().add(e.key, renderers.renderValue(e.value)) }

    private fun executionExceptionFrom(invocation: TestInvocation) =
        invocation.executionException?.let {
            jsonObject()
                .add("message", it.message)
                .add("stackTrace", toString(it))
        } ?: jsonObject()

    private fun toString(throwable: Throwable) = StringWriter().let { out ->
        throwable.printStackTrace(PrintWriter(out))
        out.toString()
    }
}