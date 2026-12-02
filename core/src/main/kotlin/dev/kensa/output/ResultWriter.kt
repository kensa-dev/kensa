package dev.kensa.output

import com.eclipsesource.json.Json
import dev.kensa.Configuration
import dev.kensa.Section.Tabs
import dev.kensa.context.TestContainer
import dev.kensa.output.json.JsonTransforms.toIndexJson
import dev.kensa.output.json.JsonTransforms.toJsonString
import dev.kensa.output.json.JsonTransforms.toJsonWith
import dev.kensa.output.search.SearchCorpusFile
import dev.kensa.output.search.SearchIndexBuilder
import dev.kensa.output.search.SearchIndexWriter
import dev.kensa.output.unfurl.UnfurlWriter
import dev.kensa.render.diagram.ComponentDiagramFactory
import dev.kensa.render.diagram.componentEdgesOf
import dev.kensa.sentence.Acronym
import dev.kensa.service.logs.LogQueryService
import dev.kensa.service.logs.LogSource
import dev.kensa.state.TestState.Disabled
import dev.kensa.state.TestState.Failed
import dev.kensa.state.TestState.NotExecuted
import dev.kensa.state.TestState.Passed
import dev.kensa.tabs.TabArtifactManager
import dev.kensa.util.IoUtil
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import com.eclipsesource.json.Json.`object` as jsonObject

internal fun printBanner(outputDir: Path, dataOnly: Boolean) =
    println(
        """
            Kensa Output :
            ${outputDir.toAbsolutePath().resolve(if (dataOnly) "indices.json" else "index.html")}
        """.trimIndent()
    )

internal const val DIAGRAM_EDGES_FILE = "diagram-edges.json"

internal fun copyStaticResources(dir: Path) {
    IoUtil.copyResource("/kensa.js", dir)
    IoUtil.copyResource("/kensa-embed.js", dir)
    IoUtil.copyResource("/logo.svg", dir)
    IoUtil.copyResource("/favicon.png", dir)
}

internal class ResultWriter(
    private val configuration: Configuration,
    private val componentDiagramFactory: ComponentDiagramFactory,
) {

    private val startedAt: Instant = Instant.now()
    private val pid: Long = ProcessHandle.current().pid()

    // The start time keeps a recycled pid from reusing an earlier partial's folder, and
    // the sequence keeps two writers of one JVM apart: a reused test fork creates a
    // writer per launcher execution, possibly within one millisecond.
    private val partialId: String = "$pid-${startedAt.toEpochMilli()}-${sequence.getAndIncrement()}"
    private val hostname: String = localHostname()
    private val partial: Boolean = configuration.partialOutput

    // Per-class files always go to the shared outputDir. The per-JVM aggregates
    // and run marker go here: the same folder normally, a folder of their own
    // when several JVMs share the output and a merge builds the top level later.
    private val aggregateDir: Path =
        if (partial) configuration.outputDir.resolve("partials").resolve(partialId) else configuration.outputDir

    // Running totals from every class written so far. Test threads finish
    // classes concurrently, so these are atomic and the marker snapshots them
    // under the write lock.
    private val classes = AtomicInteger()
    private val passed = AtomicInteger()
    private val failed = AtomicInteger()
    private val disabled = AtomicInteger()

    // One writer thread coalesces a burst of class completions into a single
    // marker write: a flush is only queued when none is already waiting, and
    // the queued flush snapshots whatever the counters hold when it runs.
    // Daemon, so a stuck flush can never hold the test JVM open.
    private val flusher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "kensa-run-marker").apply { isDaemon = true }
    }
    private val flushPending = AtomicBoolean(false)

    @Volatile
    private var finishedAt: Instant? = null

    @Volatile
    private var logSources: List<LogSource>? = null

    // Creating the writer is the start of a run: the previous bundle goes and
    // run.json marks the new one as in progress until write() finishes it.
    // Readers (the MCP server, the CLI) use the marker to tell a complete
    // bundle from one still being written or one whose JVM died.
    init {
        if (partial) aggregateDir.createDirectories() else IoUtil.recreate(configuration.outputDir)
        writeRunMarker()
    }

    private val tabArtifactManager = TabArtifactManager(if (partial) "tabs/suite/$partialId" else "tabs/suite")
    private val unfurlWriter = UnfurlWriter(configuration)

    private companion object {
        val sequence = AtomicInteger()
    }

    fun write(containers: List<TestContainer>) {
        val sortedContainers = containers.sortedBy { it.testClass.name }
        writeIndices(sortedContainers)
        writeSearchIndex(sortedContainers)
        writeConfiguration()
        if (!configuration.dataOnly) {
            writeHtml()
            if (!partial) copyStaticResources(configuration.outputDir)
        }
        finish()

        if (!partial) printBanner(configuration.outputDir, configuration.dataOnly)
    }

    fun writeTest(container: TestContainer) {
        with(configuration) {
            val tabArtifacts = tabArtifactManager.generate(container, outputDir, configuration)

            val json = toJsonWith(renderers) { methodContainer, _, invocationIndex ->
                tabArtifacts[TabArtifactManager.InvocationKey(methodContainer.method.name, invocationIndex)] ?: emptyList()
            }(container)

            val string = toJsonString()(json)

            val resultsPath: Path = outputDir.resolve("results")
            resultsPath.createDirectories()
            resultsPath.resolve("${container.testClass.name}.json").writeText(string)
        }
        unfurlWriter.write(container)
        count(container)
        scheduleMarkerFlush()
    }

    private fun scheduleMarkerFlush() {
        if (finishedAt != null) return
        if (flushPending.compareAndSet(false, true)) {
            runCatching {
                flusher.execute {
                    flushPending.set(false)
                    writeRunMarker()
                }
            }
        }
    }

    // Drains any queued flush so the final write is the last one, then closes
    // the run. A class written after this point is counted but not flushed:
    // the marker must never go back to unfinished.
    private fun finish() {
        logSources = resolveLogSources()
        finishedAt = Instant.now()
        flusher.shutdown()
        flusher.awaitTermination(10, TimeUnit.SECONDS)
        writeRunMarker()
    }

    // The user's factory or sources() can throw; the run must still finish
    // and the marker must still be written, just without logSources.
    private fun resolveLogSources(): List<LogSource>? =
        configuration.tabServiceFactories[LogQueryService::class]?.let { factory ->
            runCatching { (factory() as LogQueryService).sources() }
                .onFailure { System.err.println("Kensa: failed to resolve log sources for run.json: $it") }
                .getOrNull()
        }

    // Under the marker lock so a flush never snapshots a class's totals half applied.
    @Synchronized
    private fun count(container: TestContainer) {
        classes.incrementAndGet()
        container.methodContainers.values.forEach {
            when (it.state) {
                Passed -> passed.incrementAndGet()
                Failed -> failed.incrementAndGet()
                Disabled -> disabled.incrementAndGet()
                NotExecuted -> Unit
            }
        }
    }

    // The pid only means something on the host that ran the tests, so the
    // marker names the host and a reader elsewhere can decline to probe it.
    @Synchronized
    private fun writeRunMarker() {
        val json = jsonObject()
            .add("startedAt", startedAt.toString())
            .add("pid", pid)
            .add("hostname", hostname)
            .add("finishedAt", finishedAt?.toString())
            .add("classes", classes.get())
            .add("passed", passed.get())
            .add("failed", failed.get())
            .add("disabled", disabled.get())
        logSources?.let { sources ->
            json.add(
                "logSources",
                Json.array().apply {
                    sources.forEach {
                        add(
                            jsonObject()
                                .add("id", it.id)
                                .add("file", it.file)
                                .add("present", it.present)
                        )
                    }
                }
            )
        }
        aggregateDir.resolve("run.json").replaceWith(json.toString())
    }

    private fun writeConfiguration() =
        with(configuration) {
            val kensaVersion = ResultWriter::class.java.`package`?.implementationVersion ?: "dev"
            val json = jsonObject()
                .add("autoOpenTab", autoOpenTab.name)
                .add("autoExpandNotes", autoExpandNotes)
                .add("titleText", titleText)
                .add("issueTrackerUrl", issueTrackerUrl?.toString())
                .add("linkBaseUrl", linkBaseUrl?.toString())
                .add("unfurl", linkBaseUrl != null)
                .add("acronyms", acronymsAsJson(dictionary.acronyms))
                .add("flattenPackages", flattenOutputPackages)
                .add("packageDisplay", packageDisplay.name)
                .add("packageDisplayRoot", packageDisplayRoot)
                .add("programme", programme)
                .add("service", service)
                .add("kensaVersion", kensaVersion)
                .add("generatedAt", Instant.now().toString())
                .add("sectionOrder", Json.array().apply {
                    sectionOrder.forEach {
                        add((if (it == Tabs) Tabs else it).name)
                    }
                })

            aggregateDir.resolve("configuration.json").replaceWith(json.toString())
        }

    private fun acronymsAsJson(acronyms: Collection<Acronym>) = jsonObject().apply {
        acronyms.forEach {
            add(it.acronym, it.meaning)
        }
    }

    private fun writeHtml() {
        val html = """
            <!doctype html>
            <html lang="en">
            <head>
                <title>${configuration.titleText}</title>
                <meta charset="UTF-8" />
                <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                <link rel="icon" type="image/svg+xml" href="logo.svg" />
                <script>
                  // Stamp the theme before anything is drawn so the page never shows the other one first.
                  // Same answer App.tsx reaches: ?theme= wins, an embed follows the OS unless told, otherwise
                  // the stored choice, otherwise the OS.
                  (function () {
                    try {
                      var m = /[?&]theme=(light|dark)(?![A-Za-z])/.exec(location.hash + location.search);
                      var os = matchMedia('(prefers-color-scheme: dark)').matches;
                      var stored = /#\/embed\//.test(location.hash) ? null : localStorage.getItem('theme');
                      var dark = m ? m[1] === 'dark' : stored === 'dark' || (stored !== 'light' && os);
                      if (dark) document.documentElement.classList.add('dark');
                    } catch (ignored) { /* storage off: the page follows the machine */ }
                  })();
                </script>
            </head>
            <body>
                <div id="root"></div>
                <script src="kensa.js"></script>
            </body>
            </html>
        """.trimIndent()
        aggregateDir.resolve("index.html").replaceWith(html)
    }

    private fun writeSearchIndex(containers: List<TestContainer>) {
        val builder = SearchIndexBuilder(configuration.renderers)
        if (partial) SearchCorpusFile.write(aggregateDir, builder.collect(containers))
        else SearchIndexWriter().write(aggregateDir, builder.build(containers))
    }

    private fun writeIndices(containers: List<TestContainer>) {
        with(configuration) {
            val aggregateEntries = containers
                .flatMap { it.orderedMethodContainers }
                .flatMap { it.invocations }
                .flatMap { it.interactions }
                .toSet()
            val aggregateDiagram = componentDiagramFactory.create(aggregateEntries)

            val json = jsonObject()
                .add(
                    "indices",
                    Json.array().apply {
                        containers.forEach { add(toIndexJson(it.testClass.name)(it)) }
                    }
                )
                .add("aggregateComponentDiagram", aggregateDiagram?.toString())
            val string = toJsonString()(json)

            aggregateDir.resolve("indices.json").replaceWith(string)
        }
        if (partial) writeDiagramEdges(containers)
    }

    private fun writeDiagramEdges(containers: List<TestContainer>) {
        val json = jsonObject().add(
            "classes",
            Json.array().apply {
                containers.forEach { container ->
                    val edges = componentEdgesOf(container.orderedMethodContainers.flatMap { it.invocations }.flatMap { it.interactions })
                    add(
                        jsonObject()
                            .add("testClass", container.testClass.name)
                            .add("edges", Json.array().apply { edges.forEach { (from, to) -> add(Json.array().add(from).add(to)) } })
                    )
                }
            }
        )
        aggregateDir.resolve(DIAGRAM_EDGES_FILE).replaceWith(toJsonString()(json))
    }
}
