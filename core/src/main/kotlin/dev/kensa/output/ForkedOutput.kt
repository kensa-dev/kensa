package dev.kensa.output

import com.eclipsesource.json.Json
import com.eclipsesource.json.JsonObject
import com.eclipsesource.json.JsonValue
import dev.kensa.KensaInternalApi
import dev.kensa.output.json.JsonTransforms.toJsonString
import dev.kensa.output.search.SearchCorpus
import dev.kensa.output.search.SearchCorpusFile
import dev.kensa.output.search.SearchIndexWriter
import dev.kensa.render.diagram.ComponentDiagramFactory
import dev.kensa.util.IoUtil
import java.nio.file.Path
import java.time.Instant
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.system.exitProcess
import com.eclipsesource.json.Json.`object` as jsonObject

/** The outcome of [ForkedOutput.merge]: how many partial bundles it read and which of them never finished. */
internal class MergeResult(val partials: Int, val unfinished: List<String>) {
    val finished: Boolean get() = partials > 0 && unfinished.isEmpty()
}

/**
 * Prepares and merges the output of a test task that runs in several JVMs. Build tools call
 * [prepare] before the JVMs start and [merge] after they have all ended; in between each JVM,
 * with `kensa.output.partial=true`, writes its own aggregates under `partials/<id>/`.
 */
@KensaInternalApi
object ForkedOutput {

    private const val PARTIALS = "partials"

    internal fun prepare(outputDir: Path, pid: Long) {
        IoUtil.recreate(outputDir)
        val marker = jsonObject()
            .add("startedAt", Instant.now().toString())
            .add("pid", pid)
            .add("hostname", localHostname())
            .add("finishedAt", null as String?)
        outputDir.resolve("run.json").replaceWith(marker.toString())
    }

    internal fun merge(outputDir: Path): MergeResult {
        val partials = Partials(partialDirs(outputDir))
        outputDir.createDirectories()
        mergeIndices(outputDir, partials)
        mergeSearchIndex(outputDir, partials)
        mergeShell(outputDir, partials.dirs)
        return mergeRun(outputDir, partials)
    }

    internal fun run(args: Array<String>): Int {
        val command = args.firstOrNull()
        val pid = args.getOrNull(2)?.toLongOrNull()
        return when {
            command == "prepare" && args.size == 3 && pid != null -> {
                prepare(Path.of(args[1]), pid)
                0
            }

            command == "merge" && args.size == 2 -> {
                val outputDir = Path.of(args[1])
                val result = merge(outputDir)
                printBanner(outputDir, dataOnly = !outputDir.resolve("index.html").exists())
                if (result.finished) 0 else {
                    System.err.println(
                        if (result.partials == 0) "Kensa: no partial output found under ${args[1]}, the run is unfinished"
                        else "Kensa: the run is unfinished, no finishedAt from: ${result.unfinished.joinToString()}"
                    )
                    1
                }
            }

            else -> {
                System.err.println("Usage: ForkedOutput prepare <outputDir> <pid> | merge <outputDir>")
                2
            }
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        exitProcess(run(args))
    }

    private fun partialDirs(outputDir: Path): List<Path> =
        outputDir.resolve(PARTIALS).takeIf { it.isDirectory() }
            ?.listDirectoryEntries()?.filter { it.isDirectory() }?.sortedBy { it.name }
            ?: emptyList()

    private fun readJson(file: Path): JsonObject? =
        file.takeIf { it.exists() }?.let { runCatching { Json.parse(it.readText()).asObject() }.getOrNull() }

    /**
     * The partial folders of a merge, oldest run first. A file that is missing is not an
     * error (a JVM that never got that far also has no finishedAt), but one that exists
     * and cannot be read is a JVM killed mid-write: the partial is recorded as damaged
     * and whatever else it wrote is still merged.
     */
    private class Partials(unordered: List<Path>) {
        val damaged = sortedSetOf<String>()

        val dirs: List<Path> = unordered.sortedWith(
            compareBy<Path>({ readJson(it.resolve("run.json"))?.getString("startedAt", "") ?: "" }, { it.name })
        )

        fun <T> read(dir: Path, block: () -> T?): T? =
            try {
                block()
            } catch (e: Exception) {
                damaged.add(dir.name)
                null
            }

        fun json(dir: Path, file: String): JsonObject? =
            read(dir) { dir.resolve(file).takeIf { it.exists() }?.let { Json.parse(it.readText()).asObject() } }

        /** Entries of every partial, a class that appears in several kept once, from the latest partial. */
        fun <T> perClass(file: String, entries: (JsonObject) -> List<T>, classOf: (T) -> String): List<T> =
            dirs.flatMap { dir -> read(dir) { json(dir, file)?.let(entries) }.orEmpty() }
                .asReversed().distinctBy(classOf).asReversed()
    }

    private fun mergeIndices(outputDir: Path, partials: Partials) {
        val indices = partials
            .perClass("indices.json", { it.get("indices")?.asArray()?.map(JsonValue::asObject) ?: emptyList() }) { it.getString("testClass", "") }
            .sortedBy { it.getString("testClass", "") }

        val edges = partials
            .perClass(DIAGRAM_EDGES_FILE, { json -> json.get("classes")?.asArray()?.map(::classEdges) ?: emptyList() }) { it.first }
            .sortedBy { it.first }
            .flatMap { it.second }
        val diagram = ComponentDiagramFactory().createFromEdges(edges)

        val json = jsonObject()
            .add("indices", Json.array().apply { indices.forEach { add(it) } })
            .add("aggregateComponentDiagram", diagram?.toString())
        outputDir.resolve("indices.json").writeText(toJsonString()(json))
    }

    private fun classEdges(entry: JsonValue): Pair<String, List<Pair<String, String>>> {
        val o = entry.asObject()
        return o.getString("testClass", "") to o.get("edges").asArray().map { it.asArray()[0].asString() to it.asArray()[1].asString() }
    }

    private fun mergeSearchIndex(outputDir: Path, partials: Partials) {
        val corpora = partials.dirs.mapNotNull { dir -> partials.read(dir) { SearchCorpusFile.read(dir) } }
        val latestByClass = corpora.flatMapIndexed { i, corpus -> corpus.texts.map { it.testId to i } }.toMap()
        val corpus = corpora.mapIndexed { i, c -> SearchCorpus(c.namesByValue, c.texts.filter { latestByClass[it.testId] == i }) }
            .fold(SearchCorpus(emptyMap(), emptyList()), SearchCorpus::plus)
        SearchIndexWriter().write(outputDir, corpus.terms())
    }

    private fun mergeShell(outputDir: Path, partials: List<Path>) {
        partials.firstOrNull { it.resolve("configuration.json").exists() }
            ?.let { it.resolve("configuration.json").copyTo(outputDir.resolve("configuration.json"), overwrite = true) }
        partials.firstOrNull { it.resolve("index.html").exists() }?.let {
            it.resolve("index.html").copyTo(outputDir.resolve("index.html"), overwrite = true)
            copyStaticResources(outputDir)
        }
    }

    /** Distinct (host, pid) pairs; a partial without a readable marker is matched to a sibling by the pid prefix of its folder. */
    private fun jvmCount(markers: List<Pair<Path, JsonObject?>>): Int {
        val known = markers.mapNotNull { (_, marker) -> marker?.let { it.getString("hostname", "") to it.get("pid").toString() } }
        val orphans = markers.filter { it.second == null }.map { (dir, _) -> dir.name.substringBefore('-') }
            .filter { pid -> known.none { it.second == pid } }
        return (known.distinct().size + orphans.distinct().size)
    }

    private fun mergeRun(outputDir: Path, partialSet: Partials): MergeResult {
        val partials = partialSet.dirs
        val markers = partials.map { it to partialSet.json(it, "run.json") }
        val unfinished = markers
            .filter { (dir, marker) -> marker == null || marker.get("finishedAt")?.isString != true || dir.name in partialSet.damaged }
            .map { it.first.name }
        val present = markers.mapNotNull { it.second }
        val base = present.firstOrNull() ?: readJson(outputDir.resolve("run.json"))

        val startedAt = (present.mapNotNull { it.get("startedAt")?.takeIf(JsonValue::isString)?.asString() }.minOrNull()
            ?: base?.getString("startedAt", null)
            ?: Instant.now().toString())
        val finishedAt = if (partials.isNotEmpty() && unfinished.isEmpty()) {
            present.maxOf { it.getString("finishedAt", "") }
        } else null

        val json = jsonObject()
            .add("startedAt", startedAt)
            .add("pid", base?.getLong("pid", 0) ?: 0L)
            .add("hostname", base?.getString("hostname", "") ?: localHostname())
            .add("finishedAt", finishedAt)
        listOf("classes", "passed", "failed", "disabled").forEach { key -> json.add(key, present.sumOf { it.getInt(key, 0) }) }
        json.add("jvms", jvmCount(markers))
        if (unfinished.isNotEmpty()) json.add("unfinishedPartials", Json.array().apply { unfinished.forEach { add(it) } })
        present.firstNotNullOfOrNull { it.get("logSources")?.takeIf(JsonValue::isArray) }?.let { json.add("logSources", it) }

        outputDir.resolve("run.json").replaceWith(json.toString())
        return MergeResult(partials.size, unfinished)
    }
}
