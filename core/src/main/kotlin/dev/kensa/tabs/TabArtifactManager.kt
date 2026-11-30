
package dev.kensa.tabs

import com.eclipsesource.json.WriterConfig.MINIMAL
import dev.kensa.Configuration
import dev.kensa.KensaTab
import dev.kensa.KensaTabScope.PerInvocation
import dev.kensa.KensaTabScope.PerSuite
import dev.kensa.KensaTabVisibility.OnlyOnFailure
import dev.kensa.context.TestContainer
import dev.kensa.output.json.JsonTransforms
import dev.kensa.service.logs.LogRecord
import dev.kensa.state.TestInvocation
import dev.kensa.state.TestMethodContainer
import dev.kensa.state.TestState.Passed
import dev.kensa.util.findAllAnnotations
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.reflect.KClass
import kotlin.reflect.full.createInstance
import com.eclipsesource.json.Json.`object` as jsonObject

internal class TabArtifactManager(private val suiteDir: String = "tabs/suite") {

    data class InvocationKey(val testMethod: String, val invocationIndex: Int)

    private data class PreparedTab(
        val tab: KensaTab,
        val stableTabId: String,
        val tabIdForPath: String
    )

    private val suiteTabCache = ConcurrentHashMap<String, JsonTransforms.CustomTabContent?>()

    fun generate(
        container: TestContainer,
        outputDir: Path,
        configuration: Configuration,
    ): Map<InvocationKey, List<JsonTransforms.CustomTabContent>> {
        val classTabs: List<KensaTab> = container.testClass.findAllAnnotations<KensaTab>().toList()

        if (classTabs.isEmpty() && container.orderedMethodContainers.none { it.method.findAllAnnotations<KensaTab>().isNotEmpty() }) {
            return emptyMap()
        }

        val services = DefaultKensaTabServices().apply {
            configuration.tabServiceFactories.forEach { (type, factory) ->
                @Suppress("UNCHECKED_CAST")
                register(type as KClass<Any>) { factory() }
            }
        }

        val result = mutableMapOf<InvocationKey, List<JsonTransforms.CustomTabContent>>()

        container.orderedMethodContainers.forEach { methodContainer ->
            val methodTabs: List<KensaTab> = methodContainer.method.findAllAnnotations<KensaTab>().toList()
            val tabsForMethod: List<KensaTab> = classTabs + methodTabs
            if (tabsForMethod.isEmpty()) return@forEach

            val preparedTabs = prepareTabs(tabsForMethod)

            methodContainer.invocations.forEachIndexed { invocationIndex, invocation ->
                val key = InvocationKey(methodContainer.method.name, invocationIndex)

                val tabsForInvocation = generateForInvocation(
                    container = container,
                    methodContainer = methodContainer,
                    invocation = invocation,
                    invocationIndex = invocationIndex,
                    tabs = preparedTabs,
                    outputDir = outputDir,
                    services = services,
                )

                if (tabsForInvocation.isNotEmpty()) {
                    result[key] = tabsForInvocation
                }
            }
        }

        return result
    }

    private fun prepareTabs(tabs: List<KensaTab>): List<PreparedTab> {
        val usedIds = mutableMapOf<String, Int>()

        return tabs.map { tab ->
            val baseId = baseTabId(tab)
            val stableTabId = disambiguate(baseId, usedIds)
            PreparedTab(
                tab = tab,
                stableTabId = stableTabId,
                tabIdForPath = safePathSegment(stableTabId)
            )
        }
    }

    private fun generateForInvocation(
        container: TestContainer,
        methodContainer: TestMethodContainer,
        invocation: TestInvocation,
        invocationIndex: Int,
        tabs: List<PreparedTab>,
        outputDir: Path,
        services: KensaTabServices,
    ): List<JsonTransforms.CustomTabContent> {
        val safeClass = safePathSegment(container.testClass.name)
        val safeMethod = safePathSegment(methodContainer.method.name)

        return tabs.mapNotNull { prepared ->
            val tab = prepared.tab
            val stableTabId = prepared.stableTabId
            val tabIdForPath = prepared.tabIdForPath

            if (tab.visibility == OnlyOnFailure && invocation.state == Passed) {
                return@mapNotNull JsonTransforms.CustomTabContent(
                    tabId = stableTabId,
                    label = tab.name,
                    sourceId = tab.sourceId.takeIf { it.isNotBlank() },
                    visibility = "OnlyOnFailure"
                )
            }

            when (tab.scope) {
                PerInvocation -> {
                    val relativeFile = "tabs/$safeClass/$safeMethod/invocation-$invocationIndex/$tabIdForPath.txt"
                    renderAndWriteTab(
                        container = container,
                        methodContainer = methodContainer,
                        invocation = invocation,
                        invocationIndex = invocationIndex,
                        tab = tab,
                        stableTabId = stableTabId,
                        services = services,
                        outputDir = outputDir,
                        relativeFile = relativeFile
                    )
                }

                PerSuite -> {
                    val cacheKey = "$stableTabId::${tab.sourceId}"
                    suiteTabCache.computeIfAbsent(cacheKey) {
                        val relativeFile = "$suiteDir/$tabIdForPath.txt"
                        renderAndWriteTab(
                            container = container,
                            methodContainer = methodContainer,
                            invocation = invocation,
                            invocationIndex = 0,
                            tab = tab,
                            stableTabId = stableTabId,
                            services = services,
                            outputDir = outputDir,
                            relativeFile = relativeFile
                        )
                    }
                }
            }
        }
    }

    private fun renderAndWriteTab(
        container: TestContainer,
        methodContainer: TestMethodContainer,
        invocation: TestInvocation,
        invocationIndex: Int,
        tab: KensaTab,
        stableTabId: String,
        services: KensaTabServices,
        outputDir: Path,
        relativeFile: String
    ): JsonTransforms.CustomTabContent? {
        val baseCtx = KensaTabContext(
            tabId = stableTabId,
            tabName = tab.name,
            invocationIdentifier = null,
            testClass = container.testClass.name,
            testMethod = methodContainer.method.name,
            invocationIndex = invocationIndex,
            invocationDisplayName = invocation.parameterizedTestDescription ?: invocation.displayName,
            invocationState = invocation.state.description,
            fixtures = invocation.fixtures,
            capturedOutputs = invocation.outputs,
            attachments = invocation.attachments,
            services = services,
            outputDir = outputDir,
            sourceId = tab.sourceId
        )

        val identifierProvider: InvocationIdentifierProvider =
            tab.identifierProvider.objectInstance ?: tab.identifierProvider.createInstance()

        val invocationIdentifier = identifierProvider.identifier(baseCtx)
        val ctx = baseCtx.copy(invocationIdentifier = invocationIdentifier)

        val renderer: KensaTabRenderer =
            tab.renderer.objectInstance ?: tab.renderer.createInstance()

        val content = renderer.renderTab(ctx) ?: return null

        val text = content.text?.takeIf { it.isNotBlank() }
        if (text == null && content.entries == null) return null

        text?.let { writeFile(outputDir.resolve(relativeFile), it) }

        val relativeRecords = content.records
            ?.takeIf { it.isNotEmpty() }
            ?.let { records ->
                relativeSidecarOf(relativeFile).also { writeFile(outputDir.resolve(it), asJsonLines(records)) }
            }

        return JsonTransforms.CustomTabContent(
            tabId = stableTabId,
            label = tab.name,
            file = relativeFile.takeIf { text != null },
            mediaType = renderer.mediaType().takeIf { text != null },
            sourceId = tab.sourceId.takeIf { it.isNotBlank() },
            identifier = invocationIdentifier,
            entries = content.entries,
            records = relativeRecords
        )
    }

    private fun writeFile(path: Path, content: String) {
        path.parent.createDirectories()
        path.writeText(content)
    }

    private fun relativeSidecarOf(relativeFile: String): String = "${relativeFile.removeSuffix(".txt")}.jsonl"

    private fun asJsonLines(records: List<LogRecord>): String =
        records.joinToString(separator = "\n", postfix = "\n") { record ->
            jsonObject()
                .add("identifier", record.identifier)
                .add("text", record.text)
                .toString(MINIMAL)
        }

    private fun baseTabId(tab: KensaTab): String {
        tab.id.takeIf { it.isNotBlank() }?.let { return it }

        val rendererId = tab.renderer.qualifiedName ?: tab.renderer.simpleName ?: "Renderer"
        val providerId = tab.identifierProvider.qualifiedName ?: tab.identifierProvider.simpleName ?: "IdProvider"
        val source = tab.sourceId.takeIf { it.isNotBlank() } ?: "no-source"
        return "$rendererId:$providerId:$source:${tab.name}"
    }

    private fun disambiguate(baseId: String, used: MutableMap<String, Int>): String {
        val count = (used[baseId] ?: 0) + 1
        used[baseId] = count
        return if (count == 1) baseId else "$baseId:$count"
    }

    private fun safePathSegment(input: String): String =
        input.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
}