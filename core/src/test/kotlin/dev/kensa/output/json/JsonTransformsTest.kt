@file:OptIn(dev.kensa.KensaExperimental::class)

package dev.kensa.output.json

import com.eclipsesource.json.Json
import com.eclipsesource.json.JsonValue
import com.eclipsesource.json.WriterConfig
import dev.kensa.KensaException
import dev.kensa.context.SimpleOrgFlowSpec
import dev.kensa.fixture.FixtureSpec
import dev.kensa.output.JavaInheritedTests
import dev.kensa.parse.ParseError
import dev.kensa.parse.RenderError
import dev.kensa.render.InteractionRenderer
import dev.kensa.render.Language
import dev.kensa.render.RenderedAttributes
import dev.kensa.render.RenderedInteraction
import dev.kensa.render.Renderers
import dev.kensa.render.diagram.SequenceDiagram
import dev.kensa.sentence.RenderedSentence
import dev.kensa.sentence.RenderedToken
import dev.kensa.state.CapturedInteractions
import dev.kensa.state.Inbound
import dev.kensa.state.Party
import dev.kensa.state.TestState
import dev.kensa.util.Attributes
import dev.kensa.util.NamedValue
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever
import java.io.IOException
import java.io.Writer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class JsonTransformsTest {

    private class SampleTest {
        @Suppress("unused") fun alpha() = Unit
        @Suppress("unused") fun beta() = Unit
    }

    private abstract class KotlinBaseTests {
        @Suppress("unused") fun inheritedFromBase() = Unit
    }

    private class KotlinBaseSubTests : KotlinBaseTests()

    private data class RateQuote(val currency: String, val rate: String, val statusCode: Int, val headers: List<Pair<String, String>>)

    private val renderers = Renderers()
    private val sampleClass = SampleTest::class.java
    private val alpha: java.lang.reflect.Method = sampleClass.getDeclaredMethod("alpha")
    private val beta: java.lang.reflect.Method = sampleClass.getDeclaredMethod("beta")

    private fun render(container: dev.kensa.context.TestContainer, renderers: Renderers = this.renderers) =
        JsonTransforms.toJsonWith(renderers)(container).asObject()

    @Nested
    inner class TopLevelShape {

        @Test
        fun `populates class-level fields`() {
            val container = fakeTestContainer(
                testClass = sampleClass,
                displayName = "Sample",
                state = TestState.Failed,
                notes = "a note",
                issues = listOf("X1", "X2"),
                methodContainers = emptyList(),
            )

            val json = render(container)

            json.getString("testClass", null) shouldBe sampleClass.name
            json.getString("displayName", null) shouldBe "Sample"
            json.getString("state", null) shouldBe TestState.Failed.description
            json.getString("notes", null) shouldBe "a note"
            json.getString("packageName", null) shouldBe sampleClass.packageName
            val issues = json.get("issues").asArray()
            issues.size() shouldBe 2
            issues[0].asString() shouldBe "X1"
            issues[1].asString() shouldBe "X2"
            json.get("tests").asArray().size() shouldBe 0
        }

        @Test
        fun `serialises class-level tags`() {
            val container = fakeTestContainer(
                testClass = sampleClass,
                tags = listOf("smoke", "regression"),
                methodContainers = emptyList(),
            )

            val tags = render(container).get("tags").asArray()

            tags.size() shouldBe 2
            tags[0].asString() shouldBe "smoke"
            tags[1].asString() shouldBe "regression"
        }

        @Test
        fun `serialises class-level epics`() {
            val container = fakeTestContainer(
                testClass = sampleClass,
                epics = listOf("EPIC-1", "EPIC-2"),
                methodContainers = emptyList(),
            )

            val epics = render(container).get("epics").asArray()

            epics.size() shouldBe 2
            epics[0].asString() shouldBe "EPIC-1"
            epics[1].asString() shouldBe "EPIC-2"
        }

        @Test
        fun `serialises method-level tags`() {
            val method = fakeTestMethodContainer(
                method = alpha,
                tags = listOf("smoke", "regression"),
                invocations = listOf(fakeTestInvocation()),
            )
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val tags = render(container)
                .get("tests").asArray()[0].asObject()
                .get("tags").asArray()

            tags.size() shouldBe 2
            tags[0].asString() shouldBe "smoke"
            tags[1].asString() shouldBe "regression"
        }

        @Test
        fun `serialises method-level epics`() {
            val method = fakeTestMethodContainer(
                method = alpha,
                epics = listOf("EPIC-3"),
                invocations = listOf(fakeTestInvocation()),
            )
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val epics = render(container)
                .get("tests").asArray()[0].asObject()
                .get("epics").asArray()

            epics.size() shouldBe 1
            epics[0].asString() shouldBe "EPIC-3"
        }

        @Test
        fun `serialises the method orgFlow object`() {
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(
                fakeTestMethodContainer(method = alpha,
                    orgFlow = SimpleOrgFlowSpec("Provide", "Provide with Cancel", mapOf("product" to "FTTP")))))
            val test = render(container).get("tests").asArray()[0].asObject()
            val orgFlow = test.get("orgFlow").asObject()
            orgFlow.getString("category", null) shouldBe "Provide"
            orgFlow.getString("name", null) shouldBe "Provide with Cancel"
            orgFlow.get("attributes").asObject().getString("product", null) shouldBe "FTTP"
        }

        @Test
        fun `omits orgFlow when absent`() {
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(
                fakeTestMethodContainer(method = alpha)))
            render(container).get("tests").asArray()[0].asObject().get("orgFlow") shouldBe null
        }
    }

    @Nested
    inner class DeclaringClass {

        private fun declaringClassOf(testClass: Class<*>, method: java.lang.reflect.Method): JsonValue? {
            val container = fakeTestContainer(testClass = testClass, methodContainers = listOf(fakeTestMethodContainer(method = method)))
            return render(container).get("tests").asArray()[0].asObject().get("declaringClass")
        }

        @Test
        fun `omitted for a method declared on the test class`() {
            declaringClassOf(sampleClass, alpha).shouldBeNull()
        }

        @Test
        fun `names the superclass for an inherited Kotlin test`() {
            declaringClassOf(KotlinBaseSubTests::class.java, KotlinBaseSubTests::class.java.getMethod("inheritedFromBase"))
                ?.asString() shouldBe KotlinBaseTests::class.java.name
        }

        @Test
        fun `names the superclass for an inherited Java test`() {
            declaringClassOf(JavaInheritedTests.BaseTests::class.java, JavaInheritedTests.BaseTests::class.java.getMethod("inheritedFromBase"))
                ?.asString() shouldBe JavaInheritedTests.TestsFromABase::class.java.name
        }

        @Test
        fun `names the interface for an inherited Java default method`() {
            declaringClassOf(JavaInheritedTests.InterfaceTests::class.java, JavaInheritedTests.InterfaceTests::class.java.getMethod("inheritedFromInterface"))
                ?.asString() shouldBe JavaInheritedTests.TestsFromAnInterface::class.java.name
        }

        @Test
        fun `omitted for a Java method declared on the test class`() {
            declaringClassOf(JavaInheritedTests.BaseTests::class.java, JavaInheritedTests.BaseTests::class.java.getMethod("declaredHere"))
                .shouldBeNull()
        }
    }

    @Nested
    inner class InvocationFields {

        @Test
        fun `populates invocation-level fields and aggregates elapsed time`() {
            val invocation1 = fakeTestInvocation(elapsed = 100.milliseconds, displayName = "inv-1")
            val invocation2 = fakeTestInvocation(elapsed = 250.milliseconds, displayName = "inv-2")
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation1, invocation2))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val tests = render(container).get("tests").asArray()
            tests.size() shouldBe 1
            val methodJson = tests[0].asObject()

            methodJson.getString("testMethod", null) shouldBe "alpha"
            methodJson.getString("elapsedTime", null) shouldBe "350 Ms"
            val invocations = methodJson.get("invocations").asArray()
            invocations.size() shouldBe 2
            invocations[0].asObject().getString("displayName", null) shouldBe "inv-1"
            invocations[1].asObject().getString("displayName", null) shouldBe "inv-2"
        }

        @Test
        fun `parameterizedTestDescription takes precedence over displayName`() {
            val invocation = fakeTestInvocation(
                displayName = "plain",
                parameterizedTestDescription = "a param run",
            )
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val invJson = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()

            invJson.getString("displayName", null) shouldBe "a param run"
        }

        @Test
        fun `serialises highlights outputs fixtures and parameters`() {
            val invocation = fakeTestInvocation(
                highlightedValues = setOf(NamedValue("h", "H-VAL")),
                parameters = listOf(NamedValue("p1", 42)),
                outputNamesAndValues = setOf(NamedValue("o1", "O")),
                fixturesNamesAndValues = listOf(NamedValue("f1", "F")),
                fixtureSpecs = listOf(FixtureSpec("f1", listOf("parentA"))),
            )
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val invJson = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()

            invJson.get("highlights").asArray()[0].asString() shouldBe "H-VAL"
            invJson.get("parameters").asArray()[0].asObject().getString("p1", null) shouldBe "42"
            invJson.get("capturedOutputs").asArray()[0].asObject().getString("o1", null) shouldBe "O"
            invJson.get("fixtures").asArray()[0].asObject().getString("f1", null) shouldBe "F"
            val spec = invJson.get("fixtureSpecs").asArray()[0].asObject()
            spec.getString("key", null) shouldBe "f1"
            spec.get("parents").asArray()[0].asString() shouldBe "parentA"
        }

        @Test
        fun `serialises parameter kinds from the real value types`() {
            val invocation = fakeTestInvocation(
                parameters = listOf(
                    NamedValue("n", 42),
                    NamedValue("d", 3.5),
                    NamedValue("b", true),
                    NamedValue("s", "null"),
                    NamedValue("c", 'x'),
                    NamedValue("z", null),
                    NamedValue("o", listOf(1, 2)),
                )
            )
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val kinds = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("parameterKinds").asObject()

            kinds.getString("n", null) shouldBe "number"
            kinds.getString("d", null) shouldBe "number"
            kinds.getString("b", null) shouldBe "boolean"
            kinds.getString("s", null) shouldBe "string"
            kinds.getString("c", null) shouldBe "string"
            kinds.getString("z", null) shouldBe "null"
            kinds.getString("o", null) shouldBe "other"
        }

        @Test
        fun `serialises an empty parameterKinds object when there are no parameters`() {
            val invocation = fakeTestInvocation(parameters = emptyList())
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("parameterKinds").asObject().size() shouldBe 0
        }

        @Test
        fun `serialises sequence diagram via toString`() {
            val invocation = fakeTestInvocation(sequenceDiagram = SequenceDiagram("<svg/>"))
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .getString("sequenceDiagram", null) shouldBe "<svg/>"
        }

        @Test
        fun `serialises null sequence diagram as null`() {
            val invocation = fakeTestInvocation(sequenceDiagram = null)
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("sequenceDiagram").isNull shouldBe true
        }
    }

    @Nested
    inner class Interactions {

        @Test
        fun `parses from and to from interaction key`() {
            val invocation = fakeTestInvocation(
                interactions = setOf(interactionEntry(key = "Call from ClientA to ServiceB"))
            )
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val interaction = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("capturedInteractions").asArray()[0].asObject()

            interaction.getString("name", null) shouldBe "Call from ClientA to ServiceB"
            interaction.getString("from", null) shouldBe "ClientA"
            interaction.getString("to", null) shouldBe "ServiceB"
        }

        @Test
        fun `leaves from and to null when key does not match pattern`() {
            val invocation = fakeTestInvocation(
                interactions = setOf(interactionEntry(key = "just a plain key"))
            )
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val interaction = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("capturedInteractions").asArray()[0].asObject()

            interaction.get("from").isNull shouldBe true
            interaction.get("to").isNull shouldBe true
        }

        @Test
        fun `filters out entries with curly-brace-prefixed keys`() {
            val invocation = fakeTestInvocation(
                interactions = setOf(
                    interactionEntry(key = "{ignored} something"),
                    interactionEntry(key = "keep this"),
                )
            )
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val array = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("capturedInteractions").asArray()

            array.size() shouldBe 1
            array[0].asObject().getString("name", null) shouldBe "keep this"
        }

        @Test
        fun `filters out sdMarker entries`() {
            val invocation = fakeTestInvocation(
                interactions = setOf(
                    interactionEntry(key = CapturedInteractions.sdMarkerKey, value = "...marker..."),
                    interactionEntry(key = "a real one"),
                )
            )
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val array = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("capturedInteractions").asArray()

            array.size() shouldBe 1
            array[0].asObject().getString("name", null) shouldBe "a real one"
        }

        @Test
        fun `uses explicit InteractionId attribute when present`() {
            val invocation = fakeTestInvocation(
                interactions = setOf(
                    interactionEntry(
                        key = "the call",
                        attributes = Attributes.of(Attributes.Key.InteractionId, "id-42"),
                    )
                )
            )
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val interaction = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("capturedInteractions").asArray()[0].asObject()

            interaction.getString("id", null) shouldBe "id-42"
        }

        @Test
        fun `serialises the seam on an interaction`() {
            val topolino = object : Party { override fun asString() = "Topolino" }
            val seam = Inbound("topolino:newLineProvide", "New Line Provide", topolino, listOf("orderId"))

            val container = fakeTestContainer(
                testClass = sampleClass,
                methodContainers = listOf(
                    fakeTestMethodContainer(method = alpha, invocations = listOf(
                        fakeTestInvocation(interactions = setOf(interactionEntry(
                            key = "Provide from Orchestration to Topolino",
                            attributes = Attributes.of(Attributes.Key.Seam, seam),
                        )))
                    ))
                ),
            )

            val seamJson = render(container).get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("capturedInteractions").asArray()[0].asObject()
                .get("seam").asObject()

            seamJson.getString("id", null) shouldBe "topolino:newLineProvide"
            seamJson.getString("owner", null) shouldBe "Topolino"
            seamJson.getString("direction", null) shouldBe "inbound"
            seamJson.get("correlationFixtures").asArray()[0].asString() shouldBe "orderId"
        }

        @Test
        fun `writes the rendered values and attribute groups of a registered interaction renderer`() {
            val quoteRenderers = Renderers().apply {
                addInteractionRenderer(RateQuote::class, object : InteractionRenderer<RateQuote> {
                    override fun render(value: RateQuote, attributes: Attributes) = listOf(
                        RenderedInteraction("Quote Body", """{"currency": "${value.currency}"}""", Language.Json),
                        RenderedInteraction("Summary", "${value.currency} quoted at ${value.rate} for ${attributes.get<String>("Correlation Id")}")
                    )

                    override fun renderAttributes(value: RateQuote) = listOf(
                        RenderedAttributes("Status", setOf(NamedValue("Code", value.statusCode))),
                        RenderedAttributes("Headers", value.headers.map { NamedValue(it.first, it.second) }.toSet())
                    )
                })
            }
            val quote = RateQuote("GBPUSD", "1.2710", 200, listOf("Content-Type" to "application/json", "X-Quote-Id" to "Q-17"))

            val container = fakeTestContainer(
                testClass = sampleClass,
                methodContainers = listOf(
                    fakeTestMethodContainer(
                        method = alpha,
                        invocations = listOf(
                            fakeTestInvocation(
                                interactions = setOf(
                                    interactionEntry(
                                        key = "Rate Quote Response",
                                        value = quote,
                                        attributes = Attributes.of("Correlation Id", "C-99"),
                                    )
                                )
                            )
                        )
                    )
                ),
            )

            val rendered = render(container, quoteRenderers)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("capturedInteractions").asArray()[0].asObject()
                .get("rendered").asObject()

            val values = rendered.get("values").asArray()
            values.size() shouldBe 2
            values[0].asObject().getString("name", null) shouldBe "Quote Body"
            values[0].asObject().getString("value", null) shouldBe """{"currency": "GBPUSD"}"""
            values[0].asObject().getString("language", null) shouldBe "json"
            values[1].asObject().getString("name", null) shouldBe "Summary"
            values[1].asObject().getString("value", null) shouldBe "GBPUSD quoted at 1.2710 for C-99"
            values[1].asObject().getString("language", null) shouldBe "plainText"

            val attributes = rendered.get("attributes").asArray()
            attributes.size() shouldBe 2
            attributes[0].asObject().getString("name", null) shouldBe "Status"
            attributes[0].asObject().get("attributes").asArray()[0].asObject().getString("Code", null) shouldBe "200"
            attributes[1].asObject().getString("name", null) shouldBe "Headers"
            with(attributes[1].asObject().get("attributes").asArray()) {
                size() shouldBe 2
                get(0).asObject().getString("Content-Type", null) shouldBe "application/json"
                get(1).asObject().getString("X-Quote-Id", null) shouldBe "Q-17"
            }
        }

        @Test
        fun `falls back to a single Value entry with no attributes when no interaction renderer is registered`() {
            val container = fakeTestContainer(
                testClass = sampleClass,
                methodContainers = listOf(
                    fakeTestMethodContainer(
                        method = alpha,
                        invocations = listOf(fakeTestInvocation(interactions = setOf(interactionEntry(key = "Rate Quote Response", value = "a plain body"))))
                    )
                ),
            )

            val rendered = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("capturedInteractions").asArray()[0].asObject()
                .get("rendered").asObject()

            with(rendered.get("values").asArray()) {
                size() shouldBe 1
                get(0).asObject().getString("name", null) shouldBe "Value"
                get(0).asObject().getString("value", null) shouldBe "a plain body"
                get(0).asObject().getString("language", null) shouldBe "plainText"
            }
            rendered.get("attributes").asArray().size() shouldBe 0
        }
    }

    @Nested
    inner class ExecutionException {

        @Test
        fun `serialises null exception as empty object`() {
            val invocation = fakeTestInvocation(executionException = null)
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val exJson = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("executionException").asObject()

            exJson.size() shouldBe 0
        }

        @Test
        fun `serialises populated exception with message and stackTrace`() {
            val invocation = fakeTestInvocation(executionException = RuntimeException("boom"))
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val exJson = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("executionException").asObject()

            exJson.getString("message", null) shouldBe "boom"
            exJson.getString("stackTrace", "") shouldContain "RuntimeException"
        }
    }

    @Nested
    inner class CustomTabs {

        @Test
        fun `includes custom tabs for an invocation`() {
            val invocation = fakeTestInvocation()
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val tab = JsonTransforms.CustomTabContent(tabId = "t1", label = "Tab 1", file = "t1.txt", mediaType = "text/plain")
            val json = JsonTransforms.toJsonWith(renderers) { _, _, _ -> listOf(tab) }(container).asObject()

            val tabJson = json.get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("customTabContents").asArray()[0].asObject()

            tabJson.getString("tabId", null) shouldBe "t1"
            tabJson.getString("label", null) shouldBe "Tab 1"
            tabJson.getString("file", null) shouldBe "t1.txt"
            tabJson.getString("mediaType", null) shouldBe "text/plain"
        }

        @Test
        fun `serialises a custom tab entry as exactly tabId label file and mediaType`() {
            val invocation = fakeTestInvocation()
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val tab = JsonTransforms.CustomTabContent(tabId = "t1", label = "Tab 1", file = "t1.txt", mediaType = "text/plain")
            val json = JsonTransforms.toJsonWith(renderers) { _, _, _ -> listOf(tab) }(container).asObject()

            val tabJson = json.get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("customTabContents").asArray()[0].asObject()

            tabJson.names().toSet() shouldBe setOf("tabId", "label", "file", "mediaType")
        }

        @Test
        fun `respects custom mediaType`() {
            val invocation = fakeTestInvocation()
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val tab = JsonTransforms.CustomTabContent(tabId = "t1", label = "L", file = "t1.html", mediaType = "text/html")
            val json = JsonTransforms.toJsonWith(renderers) { _, _, _ -> listOf(tab) }(container).asObject()

            json.get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("customTabContents").asArray()[0].asObject()
                .getString("mediaType", null) shouldBe "text/html"
        }

        @Test
        fun `serialises the optional log tab keys when they are set`() {
            val invocation = fakeTestInvocation()
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val tab = JsonTransforms.CustomTabContent(
                tabId = "t1",
                label = "Logs",
                file = "t1.txt",
                mediaType = "text/plain",
                sourceId = "app",
                identifier = "inv-1",
                entries = 3,
                records = "t1.jsonl",
                visibility = "OnlyOnFailure"
            )
            val json = JsonTransforms.toJsonWith(renderers) { _, _, _ -> listOf(tab) }(container).asObject()

            val tabJson = json.get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("customTabContents").asArray()[0].asObject()

            tabJson.names().toSet() shouldBe setOf("tabId", "label", "file", "mediaType", "sourceId", "identifier", "entries", "records", "visibility")
            tabJson.getString("sourceId", null) shouldBe "app"
            tabJson.getString("identifier", null) shouldBe "inv-1"
            tabJson.getInt("entries", -1) shouldBe 3
            tabJson.getString("records", null) shouldBe "t1.jsonl"
            tabJson.getString("visibility", null) shouldBe "OnlyOnFailure"
        }

        @Test
        fun `omits file mediaType and records for a zero entry tab`() {
            val invocation = fakeTestInvocation()
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val tab = JsonTransforms.CustomTabContent(tabId = "t1", label = "Logs", sourceId = "app", identifier = "inv-1", entries = 0)
            val json = JsonTransforms.toJsonWith(renderers) { _, _, _ -> listOf(tab) }(container).asObject()

            val tabJson = json.get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("customTabContents").asArray()[0].asObject()

            tabJson.names().toSet() shouldBe setOf("tabId", "label", "sourceId", "identifier", "entries")
            tabJson.getInt("entries", -1) shouldBe 0
        }

        @Test
        fun `omits customTabContents when producer returns empty`() {
            val invocation = fakeTestInvocation()
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val invJson = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()

            invJson.get("customTabContents").shouldBeNull()
        }
    }

    @Nested
    inner class Errors {

        @Test
        fun `invocation includes renderErrors when non-empty`() {
            val errors = listOf(
                RenderError("ValueResolution", "field x not found"),
                RenderError("SentenceRender", "render failed"),
            )
            val invocation = fakeTestInvocation(renderErrors = errors)
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val arr = render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("renderErrors").asArray()

            arr.size() shouldBe 2
            arr[0].asObject().getString("type", null) shouldBe "ValueResolution"
            arr[0].asObject().getString("message", null) shouldBe "field x not found"
        }

        @Test
        fun `invocation omits renderErrors key when empty`() {
            val invocation = fakeTestInvocation(renderErrors = emptyList())
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("renderErrors")
                .shouldBeNull()
        }

        @Test
        fun `method includes parseErrors when non-empty`() {
            val errors = listOf(
                ParseError(lineNumber = 5, message = "unexpected token"),
                ParseError(lineNumber = 12, message = "missing semicolon"),
            )
            val method = fakeTestMethodContainer(method = alpha, parseErrors = errors, invocations = listOf(fakeTestInvocation()))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val arr = render(container)
                .get("tests").asArray()[0].asObject()
                .get("parseErrors").asArray()

            arr.size() shouldBe 2
            arr[0].asObject().getInt("line", 0) shouldBe 5
            arr[0].asObject().getString("message", null) shouldBe "unexpected token"
            arr[1].asObject().getInt("line", 0) shouldBe 12
        }

        @Test
        fun `parseErrors carry column and detail when known`() {
            val errors = listOf(
                ParseError(lineNumber = 5, message = "Could not parse: int x", column = 8, detail = "No transition for state A -> event B"),
                ParseError(lineNumber = 12, message = "Could not parse this statement"),
            )
            val method = fakeTestMethodContainer(method = alpha, parseErrors = errors, invocations = listOf(fakeTestInvocation()))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val arr = render(container).get("tests").asArray()[0].asObject().get("parseErrors").asArray()

            assertSoftly(arr[0].asObject()) {
                getInt("column", -1) shouldBe 8
                getString("detail", null) shouldBe "No transition for state A -> event B"
                getString("message", null) shouldBe "Could not parse: int x"
            }
            assertSoftly(arr[1].asObject()) {
                get("column").shouldBeNull()
                get("detail").shouldBeNull()
            }
        }

        @Test
        fun `renderErrors carry line when known`() {
            val errors = listOf(
                RenderError("SentenceRender", "render failed", line = 14),
                RenderError("ValueResolution", "field x not found"),
            )
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(fakeTestInvocation(renderErrors = errors)))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val arr = render(container).get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject().get("renderErrors").asArray()

            arr[0].asObject().getInt("line", -1) shouldBe 14
            arr[1].asObject().get("line").shouldBeNull()
        }

        @Test
        fun `method omits parseErrors when empty`() {
            val method = fakeTestMethodContainer(method = alpha, parseErrors = emptyList(), invocations = listOf(fakeTestInvocation()))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            render(container)
                .get("tests").asArray()[0].asObject()
                .get("parseErrors")
                .shouldBeNull()
        }
    }

    @Nested
    inner class SentenceTokens {

        private fun firstTokenJson(token: RenderedToken): JsonValue {
            val invocation = fakeTestInvocation(sentences = listOf(RenderedSentence(listOf(token), lineNumber = 1)))
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(invocation))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))
            return render(container)
                .get("tests").asArray()[0].asObject()
                .get("invocations").asArray()[0].asObject()
                .get("sentences").asArray()[0].asObject()
                .get("tokens").asArray()[0]
        }

        @Test
        fun `simple RenderedValueToken serialises types value and hint`() {
            val token = RenderedToken.RenderedValueToken(value = "v", cssClasses = setOf("kw", "x"), hint = "a hint")

            val obj = firstTokenJson(token).asObject()

            obj.get("types").asArray().size() shouldBe 2
            obj.getString("value", null) shouldBe "v"
            obj.getString("hint", null) shouldBe "a hint"
        }

        @Test
        fun `simple RenderedValueToken omits hint when null`() {
            val token = RenderedToken.RenderedValueToken(value = "v", cssClasses = setOf("kw"))

            val obj = firstTokenJson(token).asObject()

            obj.get("hint").shouldBeNull()
        }

        @Test
        fun `ErrorToken nests error structure`() {
            val token = RenderedToken.ErrorToken("something went wrong")

            val obj = firstTokenJson(token).asObject()

            obj.get("types").asArray().size() shouldBe 0
            obj.getString("value", null) shouldBe "something went wrong"
            obj.getString("hint", null) shouldBe "something went wrong"
            val inner = obj.get("tokens").asArray()[0].asObject()
            inner.getString("type", null) shouldBe "error"
            inner.getString("text", null) shouldBe "⚠ parse error"
            inner.getString("hint", null) shouldBe "something went wrong"
        }

        @Test
        fun `RenderedExpandableToken serialises parameterTokens and nested tokens`() {
            val token = RenderedToken.RenderedExpandableToken(
                value = "expand",
                cssClasses = setOf("ex"),
                name = "exp",
                parameterTokens = listOf(RenderedToken.RenderedValueToken(value = "p", cssClasses = setOf("w"))),
                expandableTokens = listOf(
                    listOf(RenderedToken.RenderedValueToken(value = "a", cssClasses = setOf("w"))),
                    listOf(RenderedToken.RenderedValueToken(value = "b", cssClasses = setOf("w"))),
                ),
            )

            val obj = firstTokenJson(token).asObject()

            obj.get("parameterTokens").asArray().size() shouldBe 1
            val groups = obj.get("tokens").asArray()
            groups.size() shouldBe 2
            groups[0].asArray()[0].asObject().getString("value", null) shouldBe "a"
            groups[1].asArray()[0].asObject().getString("value", null) shouldBe "b"
        }

        @Test
        fun `RenderedExpandableTabularToken serialises as table with headers and rows`() {
            val token = RenderedToken.RenderedExpandableTabularToken(
                value = "tbl",
                cssClasses = setOf("ex"),
                name = "tbl",
                parameterTokens = emptyList(),
                rows = listOf(
                    listOf(RenderedToken.RenderedValueToken(value = "r1c1", cssClasses = setOf("w"))),
                    listOf(RenderedToken.RenderedValueToken(value = "r2c1", cssClasses = setOf("w"))),
                ),
                headers = listOf("col1"),
            )

            val obj = firstTokenJson(token).asObject()

            val table = obj.get("tokens").asArray()[0].asObject()
            table.getString("type", null) shouldBe "table"
            table.get("headers").asArray()[0].asString() shouldBe "col1"
            val rows = table.get("rows").asArray()
            rows.size() shouldBe 2
            rows[0].asArray()[0].asObject().getString("value", null) shouldBe "r1c1"
        }
    }

    @Nested
    inner class IndexJson {

        @Test
        fun `omits class-level hasErrors when no children have errors`() {
            val methodA = fakeTestMethodContainer(method = alpha, invocations = listOf(fakeTestInvocation()))
            val methodB = fakeTestMethodContainer(method = beta, invocations = listOf(fakeTestInvocation()))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(methodA, methodB))

            val json = JsonTransforms.toIndexJson(id = "cls-1")(container).asObject()

            json.get("hasErrors").shouldBeNull()
            val children = json.get("children").asArray()
            children.size() shouldBe 2
            children[0].asObject().get("hasErrors").shouldBeNull()
            children[1].asObject().get("hasErrors").shouldBeNull()
        }

        @Test
        fun `propagates hasErrors from a child to the class level`() {
            val methodA = fakeTestMethodContainer(method = alpha, invocations = listOf(fakeTestInvocation()))
            val methodB = fakeTestMethodContainer(
                method = beta,
                invocations = listOf(fakeTestInvocation(renderErrors = listOf(RenderError("R", "m")))),
            )
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(methodA, methodB))

            val json = JsonTransforms.toIndexJson(id = "cls-1")(container).asObject()

            json.getBoolean("hasErrors", false).shouldBeTrue()
            val children = json.get("children").asArray()
            val byName = children.map { it.asObject() }.associateBy { it.getString("testMethod", null) }
            byName["alpha"]!!.get("hasErrors").shouldBeNull()
            byName["beta"]!!.getBoolean("hasErrors", false).shouldBeTrue()
        }

        @Test
        fun `child id is classId colon methodName`() {
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(fakeTestInvocation()))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            JsonTransforms.toIndexJson(id = "cls-1")(container).asObject()
                .get("children").asArray()[0].asObject()
                .getString("id", null) shouldBe "cls-1:alpha"
        }

        @Test
        fun `index class node includes tags array`() {
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(fakeTestInvocation()))
            val container = fakeTestContainer(
                testClass = sampleClass,
                tags = listOf("smoke", "regression"),
                methodContainers = listOf(method),
            )

            val tags = JsonTransforms.toIndexJson(id = "cls-1")(container).asObject()
                .get("tags").asArray()

            tags.size() shouldBe 2
            tags[0].asString() shouldBe "smoke"
            tags[1].asString() shouldBe "regression"
        }

        @Test
        fun `index child node includes tags array`() {
            val method = fakeTestMethodContainer(
                method = alpha,
                tags = listOf("smoke", "regression"),
                invocations = listOf(fakeTestInvocation()),
            )
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val tags = JsonTransforms.toIndexJson(id = "cls-1")(container).asObject()
                .get("children").asArray()[0].asObject()
                .get("tags").asArray()

            tags.size() shouldBe 2
            tags[0].asString() shouldBe "smoke"
            tags[1].asString() shouldBe "regression"
        }

        @Test
        fun `index class and child nodes include epics arrays`() {
            val method = fakeTestMethodContainer(method = alpha, epics = listOf("EPIC-3"), invocations = listOf(fakeTestInvocation()))
            val container = fakeTestContainer(testClass = sampleClass, epics = listOf("EPIC-1"), methodContainers = listOf(method))

            val json = JsonTransforms.toIndexJson(id = "cls-1")(container).asObject()

            json.get("epics").asArray().map { it.asString() } shouldBe listOf("EPIC-1")
            json.get("children").asArray()[0].asObject().get("epics").asArray().map { it.asString() } shouldBe listOf("EPIC-3")
        }

        @Test
        fun `index child carries timing per invocation`() {
            val method = fakeTestMethodContainer(
                method = alpha,
                invocations = listOf(
                    fakeTestInvocation(startTimeMs = 1000L, elapsed = 250.milliseconds),
                    fakeTestInvocation(startTimeMs = 1300L, elapsed = 75.milliseconds),
                ),
            )
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val timing = JsonTransforms.toIndexJson(id = "cls-1")(container).asObject()
                .get("children").asArray()[0].asObject().get("timing").asArray()

            timing.map { pair -> pair.asArray().map { it.asLong() } } shouldBe listOf(listOf(1000L, 250L), listOf(1300L, 75L))
        }

        @Test
        fun `index child omits timing without invocations`() {
            val method = fakeTestMethodContainer(method = alpha)
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            JsonTransforms.toIndexJson(id = "cls-1")(container).asObject()
                .get("children").asArray()[0].asObject().get("timing").shouldBeNull()
        }

        @Test
        fun `index child carries interaction and participant counts`() {
            val method = fakeTestMethodContainer(
                method = alpha,
                invocations = listOf(fakeTestInvocation(interactions = setOf(interactionEntry("Request from A to B")))),
            )
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val child = JsonTransforms.toIndexJson(id = "cls-1")(container).asObject().get("children").asArray()[0].asObject()

            child.getInt("interactions", 0) shouldBe 1
            child.get("participants").asObject().getInt("A", 0) shouldBe 1
            child.get("participants").asObject().getInt("B", 0) shouldBe 1
        }

        @Test
        fun `index child omits interaction fields without interactions`() {
            val method = fakeTestMethodContainer(method = alpha, invocations = listOf(fakeTestInvocation()))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(method))

            val child = JsonTransforms.toIndexJson(id = "cls-1")(container).asObject().get("children").asArray()[0].asObject()

            child.get("interactions").shouldBeNull()
            child.get("participants").shouldBeNull()
        }

        @Test
        fun `index child carries assertion and expandable counts and omits zeros`() {
            val withCounts = fakeTestMethodContainer(
                method = alpha,
                invocations = listOf(fakeTestInvocation(sentences = listOf(
                    RenderedSentence(listOf(RenderedToken.RenderedValueToken("Then", setOf("tk-kw")), RenderedToken.RenderedExpandableToken("x", setOf("tk-ex"), null, "x", emptyList(), emptyList())), 1),
                ))),
            )
            val without = fakeTestMethodContainer(method = beta, invocations = listOf(fakeTestInvocation()))
            val container = fakeTestContainer(testClass = sampleClass, methodContainers = listOf(withCounts, without))

            val children = JsonTransforms.toIndexJson(id = "cls-1")(container).asObject().get("children").asArray().map { it.asObject() }

            children[0].getInt("assertions", 0) shouldBe 1
            children[0].getInt("expandables", 0) shouldBe 1
            children[1].get("assertions").shouldBeNull()
            children[1].get("expandables").shouldBeNull()
        }
    }

    @Nested
    inner class JsonString {

        @Test
        fun `serialises a JsonValue as compact string`() {
            val value = Json.`object`().add("x", 1).add("y", "hello")

            JsonTransforms.toJsonString()(value) shouldBe """{"x":1,"y":"hello"}"""
        }

        @Test
        fun `wraps IOException from writer in KensaException`() {
            val failing = spy(Json.`object`().add("x", 1))
            doAnswer { throw IOException("boom") }
                .whenever(failing).writeTo(any<Writer>(), any<WriterConfig>())

            val ex = assertThrows<KensaException> { JsonTransforms.toJsonString()(failing) }
            ex.message shouldStartWith "Unable to write Json string"
        }
    }
}
