package dev.kensa.kotest

import com.eclipsesource.json.Json
import com.eclipsesource.json.JsonObject
import dev.kensa.Kensa
import io.kotest.matchers.shouldBe
import org.junit.platform.engine.discovery.DiscoverySelectors
import org.junit.platform.testkit.engine.EngineExecutionResults
import org.junit.platform.testkit.engine.EngineTestKit
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.reflect.KClass

internal class EngineRun(private val outputDir: Path, val results: EngineExecutionResults) {

    fun report(spec: KClass<*>): JsonObject = Json.parse(outputDir.resolve("results/${spec.java.name}.json").readText()).asObject()

    fun shouldHavePassed(): EngineRun = apply {
        results.testEvents().failed().list() shouldBe emptyList()
        results.containerEvents().failed().list() shouldBe emptyList()
    }
}

internal fun runSpecs(outputName: String, vararg specs: KClass<*>): EngineRun {
    val outputDir = Paths.get("build", "kotest-spec-output", outputName)
    outputDir.toFile().deleteRecursively()
    Kensa.konfigure {
        sourceLocations = listOf(Path("src/test/kotlin"))
        this.outputDir = outputDir
    }
    val results = EngineTestKit.engine("kotest")
        .selectors(*specs.map { DiscoverySelectors.selectClass(it.java) }.toTypedArray())
        .execute()
    return EngineRun(outputDir, results)
}

internal fun JsonObject.objects(name: String): List<JsonObject> = get(name).asArray().map { it.asObject() }

internal fun JsonObject.test(displayName: String): JsonObject = objects("tests").single { it.getString("displayName", null) == displayName }

internal fun JsonObject.invocation(): JsonObject = objects("invocations").single()

internal fun JsonObject.sentences(): List<String> =
    objects("sentences").map { sentence -> sentence.objects("tokens").joinToString(" ") { it.getString("value", "") } }

internal fun JsonObject.named(array: String): Map<String, String> =
    get(array).asArray().map { it.asObject() }.associate { entry -> entry.names().first().let { it to entry.getString(it, null) } }
