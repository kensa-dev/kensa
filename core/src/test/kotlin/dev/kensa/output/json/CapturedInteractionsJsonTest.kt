package dev.kensa.output.json

import com.eclipsesource.json.Json
import com.eclipsesource.json.JsonArray
import com.eclipsesource.json.WriterConfig
import dev.kensa.render.InteractionRenderer
import dev.kensa.render.RenderedAttributes
import dev.kensa.render.RenderedInteraction
import dev.kensa.render.Renderers
import dev.kensa.render.diagram.SequenceDiagramFactory
import dev.kensa.state.CapturedInteractionBuilder.Companion.from
import dev.kensa.state.CapturedInteractions
import dev.kensa.state.Inbound
import dev.kensa.state.Party
import dev.kensa.state.SetupStrategy
import dev.kensa.util.Attributes
import dev.kensa.util.NamedValue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

internal class CapturedInteractionsJsonTest {

    private enum class Side : Party {
        Client, Service;

        override fun asString(): String = name
    }

    private data class Quote(val rate: String)

    private val renderers = Renderers()

    private fun interactions(): CapturedInteractions = CapturedInteractions(SetupStrategy.Ungrouped).apply {
        isUnderTest = true
    }

    private fun CapturedInteractions.call(content: Any, descriptor: String, attributes: Attributes = Attributes.of()) =
        capture(from(Side.Client).to(Side.Service).with(content, descriptor).with(attributes))

    private fun parse(json: String): JsonArray = Json.parse(json).asArray()

    private fun idsInSvg(interactions: CapturedInteractions): List<String> =
        Regex("sequence_diagram_interaction_id=\"([^\"]+)\"")
            .findAll(SequenceDiagramFactory({ emptyList() }).create(interactions).toString())
            .map { it.groupValues[1] }
            .toList()

    @Test
    fun `equals the capturedInteractions array the report writes for the same invocation`() {
        val captured = interactions().apply {
            call("one", "First")
            divider("Break")
            call("two", "Second")
        }
        val container = fakeTestContainer(
            testClass = String::class.java,
            methodContainers = listOf(
                fakeTestMethodContainer(
                    method = String::class.java.getMethod("length"),
                    invocations = listOf(fakeTestInvocation(interactions = captured.entrySet()))
                )
            )
        )

        val reported = JsonTransforms.toJsonWith(renderers)(container).asObject()
            .get("tests").asArray()[0].asObject()
            .get("invocations").asArray()[0].asObject()
            .get("capturedInteractions").toString(WriterConfig.MINIMAL)

        captured.reportJson(renderers) shouldBe reported
    }

    @Test
    fun `leaves out dividers and time passing notes and keeps capture order`() {
        val captured = interactions().apply {
            call("one", "First")
            captureTimePassing()
            call("two", "Second")
            divider()
            call("three", "Third")
        }

        parse(captured.reportJson(renderers)).map { it.asObject().getString("name", null).substringBefore(" ") } shouldBe
            listOf("First", "Second", "Third")
    }

    @Test
    fun `ids equal the sequence diagram interaction ids in the same order`() {
        val captured = interactions().apply {
            call("one", "First")
            captureTimePassing()
            call("two", "Second")
            call("three", "Third")
        }

        val ids = parse(captured.reportJson(renderers)).map { it.asObject().getString("id", null) }

        ids shouldBe idsInSvg(captured)
        ids.size shouldBe 3
    }

    @Test
    fun `includes the seam only when the attribute is set`() {
        val seam = Inbound("svc:quote", "Quote", Side.Service, listOf("orderId"))
        val captured = interactions().apply {
            capture(from(Side.Client).with("one", "Seamed").seam(seam))
            call("two", "Plain")
        }

        val entries = parse(captured.reportJson(renderers)).map { it.asObject() }

        entries[0].get("seam").asObject().getString("id", null) shouldBe "svc:quote"
        entries[1].get("seam") shouldBe null
    }

    @Test
    fun `a renderer overriding the two argument form receives the entry attributes`() {
        renderers.addInteractionRenderer(Quote::class, object : InteractionRenderer<Quote> {
            override fun render(value: Quote, attributes: Attributes) = listOf(RenderedInteraction("Quote", value.rate))

            override fun renderAttributes(value: Quote): List<RenderedAttributes> = emptyList()

            override fun renderAttributes(value: Quote, attributes: Attributes) =
                listOf(RenderedAttributes("Tracking", setOf(NamedValue("trackingId", attributes.get<String>("trackingId")))))
        })
        val captured = interactions().apply { call(Quote("1.27"), "Quote", Attributes.of("trackingId", "T-1")) }

        val rendered = parse(captured.reportJson(renderers))[0].asObject().get("rendered").asObject()

        rendered.get("attributes").toString(WriterConfig.MINIMAL) shouldBe """[{"name":"Tracking","attributes":[{"trackingId":"T-1"}]}]"""
    }

    @Test
    fun `a renderer implementing only the one argument form renders as before`() {
        renderers.addInteractionRenderer(Quote::class, object : InteractionRenderer<Quote> {
            override fun render(value: Quote, attributes: Attributes) = listOf(RenderedInteraction("Quote", value.rate))

            override fun renderAttributes(value: Quote) = listOf(RenderedAttributes("Rate", setOf(NamedValue("rate", value.rate))))
        })
        val quote = Quote("1.27")
        val expected = listOf(RenderedAttributes("Rate", setOf(NamedValue("rate", "1.27"))))

        renderers.renderInteractionAttributes(quote) shouldBe expected
        renderers.renderInteractionAttributes(quote, Attributes.of("trackingId", "T-1")) shouldBe expected

        val captured = interactions().apply { call(quote, "Quote", Attributes.of("trackingId", "T-1")) }
        parse(captured.reportJson(renderers))[0].asObject().get("rendered").asObject().get("attributes").toString(WriterConfig.MINIMAL) shouldBe
            """[{"name":"Rate","attributes":[{"rate":"1.27"}]}]"""
    }

    @Test
    fun `a renderer that throws propagates`() {
        renderers.addInteractionRenderer(Quote::class, object : InteractionRenderer<Quote> {
            override fun render(value: Quote, attributes: Attributes): List<RenderedInteraction> = error("boom")

            override fun renderAttributes(value: Quote): List<RenderedAttributes> = emptyList()
        })
        val captured = interactions().apply { call(Quote("1.27"), "Quote") }

        assertThrows<IllegalStateException> { captured.reportJson(renderers) }
    }
}
