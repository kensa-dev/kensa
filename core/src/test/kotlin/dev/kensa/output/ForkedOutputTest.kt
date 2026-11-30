@file:OptIn(dev.kensa.KensaInternalApi::class, dev.kensa.KensaExperimental::class)

package dev.kensa.output

import com.eclipsesource.json.Json
import com.eclipsesource.json.JsonObject
import dev.kensa.Configuration
import dev.kensa.KensaTab
import dev.kensa.KensaTabScope
import dev.kensa.context.TestContainer
import dev.kensa.output.json.fakeTestContainer
import dev.kensa.output.json.fakeTestInvocation
import dev.kensa.output.json.fakeTestMethodContainer
import dev.kensa.output.json.interactionEntry
import dev.kensa.render.diagram.ComponentDiagramFactory
import dev.kensa.outputs.CapturedOutputs
import dev.kensa.attachments.Attachments
import dev.kensa.sentence.RenderedSentence
import dev.kensa.sentence.RenderedToken.RenderedValueToken
import dev.kensa.state.TestState
import dev.kensa.state.TestState.Disabled
import dev.kensa.state.TestState.Failed
import dev.kensa.state.TestState.Passed
import dev.kensa.tabs.KensaTabContext
import dev.kensa.tabs.KensaTabRenderer
import dev.kensa.util.NamedValue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.paths.shouldExist
import io.kotest.matchers.paths.shouldNotExist
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.whenever
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Path
import java.time.Instant
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText

class ForkedOutputTest {

    @Test
    fun `a forked run merges to the bundle a single writer produces`(@TempDir tempDir: Path) {
        val single = tempDir.resolve("single")
        val forked = tempDir.resolve("forked")

        writeSingle(single, classes())
        writeForked(forked, classes().let { listOf(listOf(it[0], it[2]), listOf(it[1], it[3])) })
        ForkedOutput.merge(forked)

        sameAggregates(single, forked)
    }

    @Test
    fun `a different split of the same classes merges to the same bundle`(@TempDir tempDir: Path) {
        val single = tempDir.resolve("single")
        val forked = tempDir.resolve("forked")

        writeSingle(single, classes())
        writeForked(forked, classes().let { listOf(listOf(it[3], it[0]), listOf(it[1]), listOf(it[2])) })
        ForkedOutput.merge(forked)

        sameAggregates(single, forked)
    }

    @Test
    fun `merging twice gives the same files and leaves the partials in place`(@TempDir tempDir: Path) {
        writeForked(tempDir, classes().let { listOf(listOf(it[0], it[1]), listOf(it[2], it[3])) })
        ForkedOutput.merge(tempDir)
        val files = listOf("indices.json", "search-index.json", "configuration.json", "run.json")
        val first = files.map { tempDir.resolve(it).readText() }

        ForkedOutput.merge(tempDir)

        files.map { tempDir.resolve(it).readText() } shouldBe first
        tempDir.resolve("partials/p0").shouldExist()
        tempDir.resolve("partials/p1").shouldExist()
    }

    @Test
    fun `a merged bundle that is not data only carries the page and its resources`(@TempDir tempDir: Path) {
        writeForked(tempDir, listOf(classes(), emptyList()), dataOnly = false)

        ForkedOutput.merge(tempDir)

        listOf("index.html", "kensa.js", "kensa-embed.js", "logo.svg", "favicon.png").forEach { tempDir.resolve(it).shouldExist() }
        ForkedOutput.merge(tempDir)
    }

    @Test
    fun `a partial whose run never finished leaves the merged run unfinished`(@TempDir tempDir: Path) {
        partialWriter(tempDir, "p0").also { it.writeTest(classes()[0]); it.write(listOf(classes()[0])) }
        partialWriter(tempDir, "p1").writeTest(classes()[1])

        val result = ForkedOutput.merge(tempDir)

        result.finished shouldBe false
        result.unfinished shouldBe listOf("p1")
        marker(tempDir).get("finishedAt").isNull shouldBe true
        marker(tempDir).get("unfinishedPartials").asArray().map { it.asString() } shouldBe listOf("p1")
        marker(tempDir).getInt("classes", -1) shouldBe 2
        ForkedOutput.run(arrayOf("merge", tempDir.toString())) shouldBe 1
    }

    @Test
    fun `a merge with no partials is unfinished`(@TempDir tempDir: Path) {
        ForkedOutput.prepare(tempDir, 1L)

        ForkedOutput.merge(tempDir).finished shouldBe false
        marker(tempDir).get("finishedAt").isNull shouldBe true
        ForkedOutput.run(arrayOf("merge", tempDir.toString())) shouldBe 1
    }

    @Test
    fun `the entry point succeeds on a finished run and rejects bad arguments`(@TempDir tempDir: Path) {
        writeForked(tempDir, listOf(classes()))

        ForkedOutput.run(arrayOf("merge", tempDir.toString())) shouldBe 0
        marker(tempDir).get("finishedAt").isNull shouldBe false
        marker(tempDir).get("unfinishedPartials") shouldBe null
        ForkedOutput.run(emptyArray()) shouldBe 2
        ForkedOutput.run(arrayOf("merge")) shouldBe 2
        ForkedOutput.run(arrayOf("prepare", tempDir.toString())) shouldBe 2
        ForkedOutput.run(arrayOf("prepare", tempDir.toString(), "not-a-pid")) shouldBe 2
        ForkedOutput.run(arrayOf("rebuild", tempDir.toString())) shouldBe 2
    }

    @Test
    fun `merged run counts are summed and the times span the partials`(@TempDir tempDir: Path) {
        val partials = tempDir.resolve("partials")
        partials.resolve("a").createDirectories().resolve("run.json").writeText(
            """{"startedAt":"2026-01-01T10:00:00Z","pid":1,"hostname":"h","finishedAt":"2026-01-01T10:05:00Z","classes":2,"passed":3,"failed":1,"disabled":0}"""
        )
        partials.resolve("b").createDirectories().resolve("run.json").writeText(
            """{"startedAt":"2026-01-01T09:59:00Z","pid":2,"hostname":"h","finishedAt":"2026-01-01T10:09:00Z","classes":1,"passed":1,"failed":0,"disabled":2,"logSources":[{"id":"x","file":"x.log","present":true}]}"""
        )

        ForkedOutput.merge(tempDir).finished shouldBe true

        val merged = marker(tempDir)
        merged.getString("startedAt", null) shouldBe "2026-01-01T09:59:00Z"
        merged.getString("finishedAt", null) shouldBe "2026-01-01T10:09:00Z"
        listOf("classes", "passed", "failed", "disabled").map { merged.getInt(it, -1) } shouldBe listOf(3, 4, 1, 2)
        merged.get("logSources").asArray().size() shouldBe 1
    }

    @Test
    fun `prepare clears a stale bundle and marks the run in progress`(@TempDir tempDir: Path) {
        val stale = tempDir.resolve("results").createDirectories().resolve("Old.json").also { it.writeText("{}") }
        val before = Instant.now()

        ForkedOutput.prepare(tempDir, 4242L)

        stale.shouldNotExist()
        val prepared = marker(tempDir)
        prepared.getLong("pid", -1) shouldBe 4242L
        prepared.getString("hostname", "").shouldNotBeBlank()
        prepared.get("finishedAt").isNull shouldBe true
        Instant.parse(prepared.getString("startedAt", null)).isBefore(before) shouldBe false
        tempDir.resolve("indices.json").shouldNotExist()
    }

    @Test
    fun `partial mode never deletes what is already in the shared folder`(@TempDir tempDir: Path) {
        val planted = tempDir.resolve("results").createDirectories().resolve("Planted.json").also { it.writeText("{}") }
        val writer = partialWriter(tempDir, "p0")

        writer.writeTest(classes()[0])
        writer.write(listOf(classes()[0]))

        planted.shouldExist()
        planted.readText() shouldBe "{}"
    }

    @Test
    fun `two partial writers keep both sets of results and write no top level aggregates`(@TempDir tempDir: Path) {
        val first = partialWriter(tempDir, "p0")
        val second = partialWriter(tempDir, "p1")
        val classes = classes()

        first.writeTest(classes[0])
        second.writeTest(classes[1])
        first.write(listOf(classes[0]))
        second.write(listOf(classes[1]))

        tempDir.resolve("results/${classes[0].testClass.name}.json").shouldExist()
        tempDir.resolve("results/${classes[1].testClass.name}.json").shouldExist()
        listOf("indices.json", "search-index.json", "configuration.json", "run.json").forEach { tempDir.resolve(it).shouldNotExist() }
        listOf("p0", "p1").forEach { id ->
            listOf("indices.json", "search-corpus.json", "configuration.json", "run.json", "diagram-edges.json").forEach {
                tempDir.resolve("partials/$id/$it").shouldExist()
            }
            tempDir.resolve("partials/$id/search-index.json").shouldNotExist()
        }
    }

    @Test
    fun `a PerSuite tab goes to the per JVM path and the class result points at it`(@TempDir tempDir: Path) {
        val container = suiteTabContainer()
        val writer = partialWriter(tempDir, "p7")

        writer.writeTest(container)

        val results = Json.parse(tempDir.resolve("results/${container.testClass.name}.json").readText()).asObject()
        val file = results.get("tests").asArray()[0].asObject()
            .get("invocations").asArray()[0].asObject()
            .get("customTabContents").asArray()[0].asObject()
            .getString("file", null)
        file shouldBe "tabs/suite/p7/suite.txt"
        tempDir.resolve(file).readText() shouldBe "suite"
        tempDir.resolve("tabs/suite/suite.txt").shouldNotExist()
    }

    @Test
    fun `the default partial id is the pid and the start time`(@TempDir tempDir: Path) {
        ResultWriter(configuration(tempDir).apply { partialOutput = true }, ComponentDiagramFactory())

        val ids = tempDir.resolve("partials").toFile().list()!!.toList()
        ids.size shouldBe 1
        Regex("""${ProcessHandle.current().pid()}-\d+""").matches(ids.single()) shouldBe true
    }

    @Test
    fun `a partial writer prints no banner and the merge prints it once`(@TempDir tempDir: Path) {
        val written = captureStdout { writeForked(tempDir, listOf(classes())) }
        written shouldBe ""

        val merged = captureStdout { ForkedOutput.run(arrayOf("merge", tempDir.toString())) }

        merged.lines().count { it.trim().endsWith("indices.json") } shouldBe 1
        merged.contains("Kensa Output :") shouldBe true
    }

    private fun captureStdout(block: () -> Unit): String {
        val buffer = ByteArrayOutputStream()
        val original = System.out
        System.setOut(PrintStream(buffer))
        try {
            block()
        } finally {
            System.setOut(original)
        }
        return buffer.toString()
    }

    private fun sameAggregates(single: Path, forked: Path) {
        val expectedIndices = Json.parse(single.resolve("indices.json").readText()).asObject()
        expectedIndices.get("aggregateComponentDiagram").isString shouldBe true
        forked.resolve("indices.json").readText() shouldBe single.resolve("indices.json").readText()
        forked.resolve("search-index.json").readText() shouldBe single.resolve("search-index.json").readText()
        Json.parse(single.resolve("search-index.json").readText()).asObject().get("terms").asArray().size() shouldBe 5
        listOf("classes", "passed", "failed", "disabled").forEach {
            marker(forked).getInt(it, -1).shouldNotBeNull() shouldBe marker(single).getInt(it, -2)
        }
        marker(forked).getInt("classes", -1) shouldBe 4
        marker(forked).get("finishedAt").isNull shouldBe false
        single.resolve("results").toFile().list()!!.sorted() shouldBe forked.resolve("results").toFile().list()!!.sorted()
    }

    private fun writeSingle(dir: Path, containers: List<TestContainer>) {
        ResultWriter(configuration(dir), ComponentDiagramFactory()).run {
            containers.forEach(::writeTest)
            write(containers)
        }
    }

    private fun writeForked(dir: Path, split: List<List<TestContainer>>, dataOnly: Boolean = true) {
        split.forEachIndexed { index, containers ->
            partialWriter(dir, "p$index", dataOnly).run {
                containers.forEach(::writeTest)
                write(containers)
            }
        }
    }

    private fun partialWriter(dir: Path, id: String, dataOnly: Boolean = true) =
        ResultWriter(configuration(dir, dataOnly).apply { partialOutput = true }, ComponentDiagramFactory(), id)

    private fun configuration(dir: Path, dataOnly: Boolean = true) = Configuration().apply {
        outputDir = dir
        this.dataOnly = dataOnly
    }

    private fun marker(dir: Path): JsonObject = Json.parse(dir.resolve("run.json").readText()).asObject()

    private fun classes(): List<TestContainer> = listOf(
        container(Alpha::class.java, "Client" to "Api", "shared-value", "alpha-value", Passed, Failed),
        container(Beta::class.java, "Client" to "Database", "shared-value", "beta-value", Passed, Disabled, mentions = "alpha-value"),
        container(Gamma::class.java, "Api" to "Database", "shared-value", "gamma-value", Passed, Passed),
        container(Delta::class.java, "Database" to "Api", "shared-value", "delta-value", Failed, Passed),
    )

    private fun container(testClass: Class<*>, edge: Pair<String, String>, shared: String, own: String, vararg states: TestState, mentions: String? = null): TestContainer {
        val methods = testClass.declaredMethods.sortedBy { it.name }
        val methodContainers = states.mapIndexed { i, state ->
            val invocation = fakeTestInvocation(
                fixturesNamesAndValues = listOf(NamedValue("shared", shared), NamedValue("own", own)),
                interactions = setOf(
                    interactionEntry("Request from ${edge.first} to ${edge.second}"),
                    interactionEntry("Response from ${edge.second} to ${edge.first}"),
                ),
                state = state,
                sentences = listOfNotNull(mentions?.let { RenderedSentence(listOf(RenderedValueToken("sees", setOf("wd")), RenderedValueToken(it, setOf("wd"))), lineNumber = 1) }),
            )
            fakeTestMethodContainer(method = methods[i], state = state, invocations = listOf(invocation))
        }
        return fakeTestContainer(testClass = testClass, methodContainers = methodContainers)
    }

    private fun suiteTabContainer(): TestContainer {
        val invocation = fakeTestInvocation()
        whenever(invocation.outputs).thenReturn(CapturedOutputs())
        whenever(invocation.attachments).thenReturn(Attachments())
        val method = SuiteTabbed::class.java.getDeclaredMethod("tabbed")
        val methodContainer = fakeTestMethodContainer(method = method, invocations = listOf(invocation))
        return fakeTestContainer(testClass = SuiteTabbed::class.java, methodContainers = listOf(methodContainer))
    }

    @Suppress("unused")
    private class Alpha {
        fun one() {}
        fun two() {}
    }

    @Suppress("unused")
    private class Beta {
        fun one() {}
        fun two() {}
    }

    @Suppress("unused")
    private class Gamma {
        fun one() {}
        fun two() {}
    }

    @Suppress("unused")
    private class Delta {
        fun one() {}
        fun two() {}
    }

    private class SuiteTabbed {
        @KensaTab(id = "suite", name = "Suite Tab", renderer = SuiteRenderer::class, scope = KensaTabScope.PerSuite)
        fun tabbed() = Unit
    }

    object SuiteRenderer : KensaTabRenderer {
        override fun render(ctx: KensaTabContext): String = "suite"
    }
}
