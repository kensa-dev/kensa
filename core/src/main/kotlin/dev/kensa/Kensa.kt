package dev.kensa

import dev.kensa.Section.*
import dev.kensa.render.InteractionRenderer
import dev.kensa.render.ListRendererFormat
import dev.kensa.render.Renderers
import dev.kensa.render.ValueRenderer
import dev.kensa.render.diagram.directive.UmlDirective
import dev.kensa.sentence.Acronym
import dev.kensa.sentence.Dictionary
import dev.kensa.sentence.Keyword
import dev.kensa.sentence.ProtectedPhrase
import dev.kensa.state.SetupStrategy
import dev.kensa.util.SourceCode
import org.antlr.v4.runtime.atn.PredictionMode
import java.net.URI
import java.net.URL
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.CoroutineContext
import kotlin.io.path.Path
import kotlin.reflect.KClass

private const val KENSA_OUTPUT_ROOT = "kensa.output.root"
private const val KENSA_OUTPUT_PARTIAL = "kensa.output.partial"
private const val KENSA_FAIL_ON_REPORT_ERRORS = "kensa.fail.on.report.errors"
private const val KENSA_DISABLE_OUTPUT = "kensa.disable.output"
private const val KENSA_OUTPUT_DIR = "kensa-output"
private const val KENSA_SOURCE_ID = "kensa.source.id"
private const val KENSA_SOURCE_TITLE = "kensa.source.title"
private const val KENSA_SOURCES_SUBDIR = "sources"
private const val KENSA_LINK_BASE_URL = "KENSA_LINK_BASE_URL"

fun interface KensaConfigurationProvider {
    operator fun invoke(): Configuration
}

object StaticKensaConfigurationProvider : KensaConfigurationProvider {
    override fun invoke(): Configuration = Kensa.configuration
}

object Kensa {
    internal val configuration: Configuration = Configuration()

    @JvmStatic
    fun configure() = KensaConfigurator(configuration)
    fun konfigure(block: Configuration.() -> Unit) {
        configuration.apply(block)
    }
}

class KensaConfigurator(private val configuration: Configuration) {

    fun withIssueTrackerUrl(url: URL): KensaConfigurator = apply { configuration.issueTrackerUrl = url }
    fun withLinkBaseUrl(url: URL): KensaConfigurator = apply { configuration.linkBaseUrl = url }

    fun withOutputDir(dir: String): KensaConfigurator = withOutputDir(Paths.get(dir))
    fun withOutputDir(dir: Path): KensaConfigurator = apply {
        if (configuration.dataOnly || configuration.partialOutput) return@apply
        require(dir.isAbsolute) { "OutputDir must be absolute." }
        configuration.outputDir = if (dir.endsWith(KENSA_OUTPUT_DIR)) dir else dir.resolve(KENSA_OUTPUT_DIR)
    }

    fun withOutputDisabled(): KensaConfigurator = apply { configuration.isOutputEnabled = false }

    fun withListRendererFormat(format: ListRendererFormat): KensaConfigurator = apply { configuration.renderers.setListRendererFormat(format) }
    fun <T : Any> withValueRenderer(klass: Class<T>, renderer: ValueRenderer<out T>): KensaConfigurator = apply { configuration.renderers.addValueRenderer(klass, renderer) }
    fun <T : Any> withValueRenderer(klass: KClass<T>, renderer: ValueRenderer<out T>): KensaConfigurator = apply { configuration.renderers.addValueRenderer(klass, renderer) }
    fun <T : Any> withInteractionRenderer(klass: Class<T>, renderer: InteractionRenderer<out T>): KensaConfigurator = apply { configuration.renderers.addInteractionRenderer(klass, renderer) }
    fun <T : Any> withInteractionRenderer(klass: KClass<T>, renderer: InteractionRenderer<out T>): KensaConfigurator = apply { configuration.renderers.addInteractionRenderer(klass, renderer) }

    fun withProtectedPhrases(vararg phrases: ProtectedPhrase): KensaConfigurator = apply { configuration.dictionary.putProtectedPhrases(*phrases) }
    fun withAcronyms(vararg acronyms: Acronym): KensaConfigurator = apply { configuration.dictionary.putAcronyms(*acronyms) }
    fun withKeywords(vararg keywords: String): KensaConfigurator = apply { configuration.dictionary.putKeywords(*keywords) }
    fun withKeywords(vararg keywords: Keyword): KensaConfigurator = apply { configuration.dictionary.putKeywords(*keywords) }

    fun withSectionOrder(vararg order: Section): KensaConfigurator = apply { configuration.sectionOrder = order.toList() }

    fun withAutoOpenTab(tab: Tab): KensaConfigurator = apply { configuration.autoOpenTab = tab }
    fun withAutoExpandNotes(value: Boolean): KensaConfigurator = apply { configuration.autoExpandNotes = value }

    fun withSetupStrategy(setupStrategy: SetupStrategy): KensaConfigurator = apply { configuration.setupStrategy = setupStrategy }

    fun withCoroutineContextProviders(vararg providers: () -> CoroutineContext): KensaConfigurator = apply { configuration.coroutineContextProviders += providers }

    fun withTabSize(tabSize: Int): KensaConfigurator = apply { configuration.tabSize = tabSize }

    fun withFlattenOutputPackages(value: Boolean): KensaConfigurator = apply { configuration.flattenOutputPackages = value }
    fun withPackageDisplayMode(packageDisplay: PackageDisplay): KensaConfigurator = apply { configuration.packageDisplay = packageDisplay }
    fun withPackageDisplayRoot(root: String): KensaConfigurator = apply { configuration.packageDisplayRoot = root }

    fun withProgramme(programme: String): KensaConfigurator = apply { configuration.programme = programme }
    fun withService(service: String): KensaConfigurator = apply { configuration.service = service }

    fun withSourceLocations(vararg locations: Path): KensaConfigurator = apply { configuration.sourceLocations = locations.toList() }

    fun withTitleText(titleText: String): KensaConfigurator = apply { configuration.titleText = titleText }

    fun withAntlrPredicationMode(mode: PredictionMode): KensaConfigurator = apply { configuration.antlrPredicationMode = mode }
    fun withAntlrErrorListenerDisabled(value: Boolean): KensaConfigurator = apply { configuration.antlrErrorListenerDisabled = value }

    /** Makes report errors fail the build; the report renders the same either way. See [Configuration.failOnReportErrors]. */
    fun withFailOnReportErrors(value: Boolean): KensaConfigurator = apply { configuration.failOnReportErrors = value }
}

enum class PackageDisplay {
    Hidden,
    HideCommonPackages,
    ShowFullPackage,
}

enum class Section {
    Exception,
    Sentences,
    Tabs
}

enum class Tab {
    CapturedInteractions,
    CapturedOutputs,
    Parameters,
    SequenceDiagram,
    None
}

class Configuration {

    internal val dictionary: Dictionary = Dictionary()
    var sourceLocations: List<Path> = emptyList()
    internal val sourceCode: SourceCode by lazy { SourceCode({ sourceLocations }) }
    internal val tabServiceFactories: ConcurrentHashMap<KClass<*>, () -> Any> = ConcurrentHashMap()

    fun <T : Any> registerTabService(type: KClass<T>, factory: () -> T) {
        tabServiceFactories[type] = factory
    }

    private val extras = ConcurrentHashMap<KClass<*>, Any>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> getExtra(type: KClass<T>): T? = extras[type] as T?

    fun <T : Any> putExtra(type: KClass<T>, value: T) {
        extras[type] = value
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> computeExtraIfAbsent(type: KClass<T>, factory: () -> T): T =
        extras.computeIfAbsent(type) { factory() } as T

    val renderers: Renderers = Renderers()

    // Invoked on the test thread each time Kensa assembles the coroutine context for a polling block
    // (thenEventually/thenContinually), so a ThreadLocal.asContextElement() provider captures the
    // calling thread's current value. Lets user thread locals survive the Dispatchers.IO dispatch.
    val coroutineContextProviders: MutableList<() -> CoroutineContext> = CopyOnWriteArrayList()
    var dataOnly: Boolean = !System.getProperty(KENSA_SOURCE_ID).isNullOrBlank()
    // The id the report prefixes to every class id: the source's own in site mode,
    // "default" for a bundle served without a manifest.
    internal val sourceId: String = System.getProperty(KENSA_SOURCE_ID)?.takeIf { it.isNotBlank() } ?: "default"
    var outputDir: Path = run {
        val root = Path(System.getProperty(KENSA_OUTPUT_ROOT, System.getProperty("java.io.tmpdir")))
        val sourceId = System.getProperty(KENSA_SOURCE_ID)
        if (!sourceId.isNullOrBlank()) {
            root.resolve(KENSA_SOURCES_SUBDIR).resolve(sourceId)
        } else {
            root.resolve(KENSA_OUTPUT_DIR)
        }
    }
        // In site mode (kensa.source.id set, dataOnly) the per-source bundle dir is authoritative.
        // Ignore direct overrides so a custom ConfigurationProvider can't clobber it. Partial mode does the
        // same: the build tool owns the shared folder. The property initializer above bypasses this
        // setter, so the site path is still established.
        set(value) {
            if (dataOnly || partialOutput) return
            field = value
        }
    internal var partialOutput: Boolean = System.getProperty(KENSA_OUTPUT_PARTIAL).toBoolean()
    var flattenOutputPackages: Boolean = false
    // Setting the property at all disables output, so a bare -Dkensa.disable.output works.
    // An explicit "false" is the escape hatch for a property whose name is already a negative.
    var isOutputEnabled: Boolean = System.getProperty(KENSA_DISABLE_OUTPUT)
        ?.equals("false", ignoreCase = true)
        ?: true
    var antlrPredicationMode: PredictionMode = PredictionMode.LL
    var antlrErrorListenerDisabled: Boolean = true

    /**
     * When true, report errors fail the build: a parse error, or a render error on any invocation.
     * The report renders the same either way; this only decides whether its errors fail. Under JUnit
     * and Kotest the class fails once it has finished, after its results are written, and the tests
     * keep their own results; under TestNG the test with the errors fails. Off by default.
     *
     * The system property `kensa.fail.on.report.errors` (`true` or `false`) decides when it is set
     * and not blank, whatever is configured here.
     */
    var failOnReportErrors: Boolean = false
        get() = System.getProperty(KENSA_FAIL_ON_REPORT_ERRORS)?.takeIf { it.isNotBlank() }?.toBoolean() ?: field
    val sequenceDiagram: SequenceDiagramConfiguration = SequenceDiagramConfiguration()

    @Deprecated(
        "Use sequenceDiagram { } instead. Assigning umlDirectives clears prior directives and invalidates any retained ParticipantHandle from a previous sequenceDiagram block."
    )
    var umlDirectives: List<UmlDirective>
        get() = sequenceDiagram.directivesSnapshot()
        set(value) {
            sequenceDiagram.replaceDirectives(value)
        }
    var issueTrackerUrl: URL? = null

    // The report's stable address, e.g. a CI artifact URL such as TeamCity's .lastSuccessful,
    // so links copied from the report point at the latest run rather than a local file.
    // The env var lets a CI job set it without touching test code, so it wins.
    var linkBaseUrl: URL? = null
        get() = System.getenv(KENSA_LINK_BASE_URL)?.takeIf { it.isNotBlank() }?.let { URI(it).toURL() } ?: field
    var tabSize: Int = 4
    var autoOpenTab: Tab = Tab.None
    var autoExpandNotes: Boolean = false
    var packageDisplay: PackageDisplay = PackageDisplay.HideCommonPackages
    var packageDisplayRoot: String? = null
    var programme: String? = null
    var service: String? = null
    var setupStrategy: SetupStrategy = SetupStrategy.Ungrouped
    var titleText: String = System.getProperty(KENSA_SOURCE_TITLE, "Index")

    private var _sectionOrder: List<Section> = listOf(Tabs, Sentences, Exception)
    var sectionOrder: List<Section>
        get() = _sectionOrder
        set(order) {
            require(order.toSet() == Section.entries.toSet() && order.size == Section.entries.size) {
                "Section order must list every section exactly once, got $order"
            }
            _sectionOrder = order
        }

    fun keywords(vararg keywords: String) = dictionary.putKeywords(*keywords)
    fun keywords(vararg keywords: Keyword) = dictionary.putKeywords(*keywords)

    @Deprecated("Renamed to keywords, to match KensaConfigurator.withKeywords.", ReplaceWith("keywords(*keywords)"))
    fun keyWords(vararg keywords: String) = dictionary.putKeywords(*keywords)

    @Deprecated("Renamed to keywords, to match KensaConfigurator.withKeywords.", ReplaceWith("keywords(*keywords)"))
    fun keyWords(vararg keywords: Keyword) = dictionary.putKeywords(*keywords)
    fun acronyms(vararg acronyms: Acronym) = dictionary.putAcronyms(*acronyms)
    fun protectedPhrases(vararg phrases: ProtectedPhrase) = dictionary.putProtectedPhrases(*phrases)
}

class RendererConfiguration(@PublishedApi internal val renderers: Renderers) {
    inline fun <reified T : Any> valueRenderer(renderer: ValueRenderer<T>) {
        renderers.addValueRenderer(T::class, renderer)
    }

    inline fun <reified T : Any> interactionRenderer(renderer: InteractionRenderer<T>) {
        renderers.addInteractionRenderer(T::class, renderer)
    }
}

fun Configuration.withRenderers(block: RendererConfiguration.() -> Unit) = RendererConfiguration(this.renderers).block()

fun Configuration.sequenceDiagram(block: SequenceDiagramConfiguration.() -> Unit) {
    sequenceDiagram.reset()
    sequenceDiagram.apply(block)
}

inline fun <reified T : Any> Configuration.getExtra(): T? = getExtra(T::class)
inline fun <reified T : Any> Configuration.putExtra(value: T) = putExtra(T::class, value)
inline fun <reified T : Any> Configuration.computeExtraIfAbsent(noinline factory: () -> T): T =
    computeExtraIfAbsent(T::class, factory)
