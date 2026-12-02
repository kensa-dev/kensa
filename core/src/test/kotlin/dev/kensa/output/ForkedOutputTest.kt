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
import dev.kensa.attachments.Attachments
import dev.kensa.outputs.CapturedOutputs
import dev.kensa.render.diagram.ComponentDiagramFactory
import dev.kensa.sentence.RenderedSentence
import dev.kensa.sentence.RenderedToken.RenderedValueToken
import dev.kensa.state.TestState
import dev.kensa.state.TestState.Disabled
import dev.kensa.state.TestState.Failed
import dev.kensa.state.TestState.Passed
import dev.kensa.tabs.KensaTabContext
import dev.kensa.tabs.KensaTabRenderer
import dev.kensa.util.NamedValue
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.paths.shouldExist
import io.kotest.matchers.paths.shouldNotExist
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.whenever
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.io.path.listDirectoryEntries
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
        partialIds(tempDir).size shouldBe 2
        partialIds(tempDir).forEach { tempDir.resolve("partials/$it").shouldExist() }
    }

    @Test
    fun `a merged bundle that is not data only carries the page and its resources`(@TempDir tempDir: Path) {
        writeForked(tempDir, listOf(classes(), emptyList()), dataOnly = false)

        ForkedOutput.merge(tempDir)

        listOf("index.html", "kensa.js", "kensa-embed.js", "logo.svg", "favicon.png").forEach { tempDir.resolve(it).shouldExist() }
    }

    @Test
    fun `a second merge over existing static resources succeeds`(@TempDir tempDir: Path) {
        writeForked(tempDir, listOf(classes(), emptyList()), dataOnly = false)
        ForkedOutput.merge(tempDir)

        ForkedOutput.merge(tempDir).finished shouldBe true

        tempDir.resolve("kensa.js").shouldExist()
    }

    @Test
    fun `a partial whose run never finished leaves the merged run unfinished`(@TempDir tempDir: Path) {
        partialWriter(tempDir).also { it.writeTest(classes()[0]); it.write(listOf(classes()[0])) }
        partialWriter(tempDir).writeTest(classes()[1])
        val unfinishedId = partialIds(tempDir)[1]

        val result = ForkedOutput.merge(tempDir)

        result.finished shouldBe false
        result.unfinished shouldBe listOf(unfinishedId)
        marker(tempDir).get("finishedAt").isNull shouldBe true
        marker(tempDir).get("unfinishedPartials").asArray().map { it.asString() } shouldBe listOf(unfinishedId)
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
    fun `the entry point succeeds on a finished run`(@TempDir tempDir: Path) {
        writeForked(tempDir, listOf(classes()))

        ForkedOutput.run(arrayOf("merge", tempDir.toString())) shouldBe 0

        marker(tempDir).get("finishedAt").isNull shouldBe false
        marker(tempDir).get("unfinishedPartials") shouldBe null
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "merge", "prepare dir", "prepare dir not-a-pid", "rebuild dir"])
    fun `the entry point rejects bad arguments`(arguments: String) {
        ForkedOutput.run(arguments.split(" ").filter { it.isNotEmpty() }.toTypedArray()) shouldBe 2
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
        val writer = partialWriter(tempDir)

        writer.writeTest(classes()[0])
        writer.write(listOf(classes()[0]))

        planted.shouldExist()
        planted.readText() shouldBe "{}"
    }

    @Test
    fun `two partial writers keep both sets of results and write no top level aggregates`(@TempDir tempDir: Path) {
        val first = partialWriter(tempDir)
        val second = partialWriter(tempDir)
        val classes = classes()

        first.writeTest(classes[0])
        second.writeTest(classes[1])
        first.write(listOf(classes[0]))
        second.write(listOf(classes[1]))

        tempDir.resolve("results/${classes[0].testClass.name}.json").shouldExist()
        tempDir.resolve("results/${classes[1].testClass.name}.json").shouldExist()
        listOf("indices.json", "search-index.json", "configuration.json", "run.json").forEach { tempDir.resolve(it).shouldNotExist() }
        partialIds(tempDir).forEach { id ->
            listOf("indices.json", "search-corpus.json", "configuration.json", "run.json", "diagram-edges.json").forEach {
                tempDir.resolve("partials/$id/$it").shouldExist()
            }
            tempDir.resolve("partials/$id/search-index.json").shouldNotExist()
        }
    }

    @Test
    fun `a PerSuite tab goes to the per JVM path and the class result points at it`(@TempDir tempDir: Path) {
        val container = suiteTabContainer()
        val writer = partialWriter(tempDir)
        val id = partialIds(tempDir).single()

        writer.writeTest(container)

        val results = Json.parse(tempDir.resolve("results/${container.testClass.name}.json").readText()).asObject()
        val file = results.get("tests").asArray()[0].asObject()
            .get("invocations").asArray()[0].asObject()
            .get("customTabContents").asArray()[0].asObject()
            .getString("file", null)
        file shouldBe "tabs/suite/$id/suite.txt"
        tempDir.resolve(file).readText() shouldBe "suite"
        tempDir.resolve("tabs/suite/suite.txt").shouldNotExist()
    }

    @Test
    fun `the default partial id is the pid, the start time and a sequence`(@TempDir tempDir: Path) {
        ResultWriter(configuration(tempDir).apply { partialOutput = true }, ComponentDiagramFactory())

        val ids = tempDir.resolve("partials").toFile().list()!!.toList()
        ids.size shouldBe 1
        Regex("""${ProcessHandle.current().pid()}-\d+-\d+""").matches(ids.single()) shouldBe true
    }

    @Test
    fun `a partial writer prints no banner and the merge prints it once`(@TempDir tempDir: Path) {
        val written = captureStdout { writeForked(tempDir, listOf(classes())) }
        written shouldBe ""

        val merged = captureStdout { ForkedOutput.run(arrayOf("merge", tempDir.toString())) }

        merged.lines().count { it.trim().endsWith("indices.json") } shouldBe 1
        merged.contains("Kensa Output :") shouldBe true
    }

    @Test
    fun `writers created back to back in one JVM get separate partial folders and keep all classes`(@TempDir tempDir: Path) {
        val classes = classes()
        val writers = classes.map { ResultWriter(configuration(tempDir).apply { partialOutput = true }, ComponentDiagramFactory()) }

        writers.forEachIndexed { i, writer -> writer.writeTest(classes[i]); writer.write(listOf(classes[i])) }
        ForkedOutput.merge(tempDir).partials shouldBe classes.size

        indexedClasses(tempDir) shouldContainExactly classes.map { it.testClass.name }.sorted()
    }

    @Test
    fun `many writers created back to back in one JVM each get their own partial folder`(@TempDir tempDir: Path) {
        repeat(300) { ResultWriter(configuration(tempDir).apply { partialOutput = true }, ComponentDiagramFactory()) }

        partialIds(tempDir).size shouldBe 300
    }

    @Test
    fun `partials from the same JVM count as one JVM`(@TempDir tempDir: Path) {
        val classes = classes()
        writeForked(tempDir, listOf(listOf(classes[0]), listOf(classes[1]), listOf(classes[2])))
        partialIds(tempDir).drop(1).forEach { runInOtherJvm(tempDir, it) }

        ForkedOutput.merge(tempDir)

        marker(tempDir).getInt("jvms", -1) shouldBe 2
    }

    @Test
    fun `a partial with a damaged run marker still counts as one JVM`(@TempDir tempDir: Path) {
        writeForked(tempDir, listOf(listOf(classes()[0])))
        val run = tempDir.resolve("partials/${partialIds(tempDir).single()}/run.json")
        run.writeText(run.readText().take(10))

        ForkedOutput.merge(tempDir)

        marker(tempDir).getInt("jvms", -1) shouldBe 1
    }

    @Test
    fun `a merge with no partials records zero JVMs`(@TempDir tempDir: Path) {
        ForkedOutput.prepare(tempDir, 1L)

        ForkedOutput.merge(tempDir)

        marker(tempDir).getInt("jvms", -1) shouldBe 0
    }

    @Test
    fun `a merge records how many JVMs it merged`(@TempDir tempDir: Path) {
        writeForked(tempDir, classes().let { listOf(listOf(it[0], it[1]), listOf(it[2], it[3])) })
        runInOtherJvm(tempDir, partialIds(tempDir).last())

        ForkedOutput.merge(tempDir)

        marker(tempDir).getInt("jvms", -1) shouldBe 2
    }

    @Test
    fun `a single writer's run marker carries no JVM count`(@TempDir tempDir: Path) {
        writeSingle(tempDir, classes())

        marker(tempDir).get("jvms") shouldBe null
    }

    @ParameterizedTest
    @ValueSource(strings = ["indices.json", "diagram-edges.json", "search-corpus.json", "run.json"])
    fun `a torn file in one partial leaves the merge complete with that partial unfinished`(file: String, @TempDir tempDir: Path) {
        val classes = classes()
        writeForked(tempDir, listOf(listOf(classes[0], classes[2]), listOf(classes[1], classes[3])))
        val damaged = partialIds(tempDir).first()
        val torn = tempDir.resolve("partials/$damaged/$file")
        torn.writeText(torn.readText().take(torn.readText().length / 2))

        val result = ForkedOutput.merge(tempDir)

        result.unfinished shouldBe listOf(damaged)
        result.finished shouldBe false
        indexedClasses(tempDir).shouldContainAll(listOf(classes[1], classes[3]).map { it.testClass.name })
        marker(tempDir).get("unfinishedPartials").asArray().map { it.asString() } shouldBe listOf(damaged)
    }

    @Test
    fun `a partial's files are written without leaving temporary files behind`(@TempDir tempDir: Path) {
        writeForked(tempDir, listOf(classes()))

        val leftovers = tempDir.resolve("partials/${partialIds(tempDir).single()}").listDirectoryEntries().map { it.name }.filter { it.endsWith(".tmp") }

        leftovers shouldBe emptyList()
    }

    @Test
    fun `classes written from several threads of one JVM all reach the merged bundle`(@TempDir tempDir: Path) {
        val classes = classes()
        val writer = partialWriter(tempDir)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(classes.size)
        val futures = classes.map { container -> pool.submit { start.await(); writer.writeTest(container) } }
        start.countDown()
        futures.forEach { it.get() }
        pool.shutdown()
        writer.write(classes)

        ForkedOutput.merge(tempDir).finished shouldBe true

        tempDir.resolve("results").listDirectoryEntries().map { it.name }.sorted() shouldBe classes.map { "${it.testClass.name}.json" }.sorted()
        indexedClasses(tempDir) shouldContainExactly classes.map { it.testClass.name }.sorted()
        listOf("classes", "passed", "failed", "disabled").map { marker(tempDir).getInt(it, -1) } shouldBe listOf(4, 5, 2, 1)
    }

    @Test
    fun `a class written by two JVMs appears once in the merged indices and search index`(@TempDir tempDir: Path) {
        val classes = classes()
        val expected = tempDir.resolve("expected")
        writeSingle(expected, listOf(classes[0], classes[1]))
        val merged = tempDir.resolve("merged")
        writeForked(merged, listOf(listOf(classes[0]), listOf(classes[0], classes[1])))

        ForkedOutput.merge(merged)

        merged.resolve("indices.json").readText() shouldBe expected.resolve("indices.json").readText()
        merged.resolve("search-index.json").readText() shouldBe expected.resolve("search-index.json").readText()
    }

    private fun runInOtherJvm(dir: Path, id: String) {
        val run = dir.resolve("partials/$id/run.json")
        run.writeText(run.readText().replace(Regex("\"pid\":\\d+"), "\"pid\":424242"))
    }

    private fun indexedClasses(dir: Path): List<String> =
        Json.parse(dir.resolve("indices.json").readText()).asObject().get("indices").asArray().map { it.asObject().getString("testClass", "") }.sorted()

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
            marker(forked).getInt(it, -1) shouldBe marker(single).getInt(it, -2)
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
        split.forEach { containers ->
            partialWriter(dir, dataOnly).run {
                containers.forEach(::writeTest)
                write(containers)
            }
        }
    }

    private fun partialWriter(dir: Path, dataOnly: Boolean = true): ResultWriter =
        ResultWriter(configuration(dir, dataOnly).apply { partialOutput = true }, ComponentDiagramFactory())

    private fun partialIds(dir: Path): List<String> =
        dir.resolve("partials").takeIf { it.exists() }?.listDirectoryEntries()?.map { it.name }?.sortedBy { it.split('-').let { parts -> parts[1].toLong() * 1_000_000 + (parts.getOrNull(2)?.toLong() ?: 0) } } ?: emptyList()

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
