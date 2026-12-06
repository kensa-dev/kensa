package dev.kensa.context

import dev.kensa.Configuration
import dev.kensa.KensaConfigurationProvider
import dev.kensa.KensaException
import dev.kensa.StaticKensaConfigurationProvider
import dev.kensa.fixture.ParameterFixtureSeeder
import dev.kensa.output.ResultWriter
import dev.kensa.parse.CompositeParserDelegate
import dev.kensa.parse.MethodParser
import dev.kensa.parse.ParserCache
import dev.kensa.parse.TestInvocationParser
import dev.kensa.parse.java.JavaParserDelegate
import dev.kensa.parse.kotlin.KotlinParserDelegate
import dev.kensa.render.diagram.ComponentDiagramFactory
import dev.kensa.render.diagram.SequenceDiagramFactory
import dev.kensa.state.ReportErrors
import dev.kensa.state.TestInvocation
import dev.kensa.state.TestInvocationFactory
import dev.kensa.state.TestMethodContainer
import java.lang.reflect.Method
import java.util.*
import java.util.concurrent.atomic.AtomicReference
import kotlin.reflect.KClass
import kotlin.reflect.full.createInstance
import kotlin.reflect.full.isSubclassOf

@dev.kensa.KensaInternalApi
class KensaLifecycleManager private constructor(
    val configuration: Configuration,
    private val kensaContext: KensaContext,
    private val resultWriter: Lazy<ResultWriter>,
    private val parameterFixtureSeeder: ParameterFixtureSeeder,
) {


    val isOutputEnabled: Boolean get() = configuration.isOutputEnabled

    fun beforeClass(testClass: Class<*>, displayName: String): TestContainer? {
        if (!isOutputEnabled) return null
        return kensaContext.createTestContainer(testClass, displayName)
    }

    fun beforeTest(testClass: Class<*>, testMethod: Method) {
        // The first Kensa test to start is the start of the run. Forcing the
        // writer here, rather than when the first result lands, replaces the
        // previous bundle and writes run.json before any test body executes.
        // Not in beforeClass: a JUnit @BeforeAll that calls Kensa.konfigure
        // (a documented placement) runs after the BeforeAllCallback, so the
        // output dir is only settled by the time the first test starts.
        if (isOutputEnabled) resultWriter.value
        TestContext(testClass, testMethod, configuration.setupStrategy).also {
            TestContextHolder.bindToCurrentThread(it)
        }
        ExpandableInvocationContextHolder.bindToCurrentThread(ExpandableInvocationContext())
        RenderedValueInvocationContextHolder.bindToCurrentThread(RenderedValueInvocationContext())
    }

    fun startInvocation(instance: Any, testClass: Class<*>, testMethod: Method, arguments: List<Any?>, displayName: String): UUID? {
        if (!isOutputEnabled) return null
        TestContextHolder.testContext().let { parameterFixtureSeeder.seed(testMethod, arguments.toTypedArray(), it.fixtures, it.renderErrors) }
        return kensaContext.startTestInvocation(
            instance,
            testClass,
            testMethod,
            arguments,
            displayName,
            System.currentTimeMillis(),
            TestContextHolder.testContext(),
        )
    }

    fun endInvocation(testClass: Class<*>, testMethod: Method, invocationId: UUID?, exception: Throwable?) {
        end(testClass, testMethod, invocationId, exception)
    }

    fun endInvocationReportingErrors(testClass: Class<*>, testMethod: Method, invocationId: UUID?, exception: Throwable?): String? {
        val (methodContainer, invocation) = end(testClass, testMethod, invocationId, exception) ?: return null
        if (!isFailingOnReportErrors) return null
        return ReportErrors.summaryOf(testClass, methodContainer, invocation)
    }

    private fun end(testClass: Class<*>, testMethod: Method, invocationId: UUID?, exception: Throwable?): Pair<TestMethodContainer, TestInvocation>? {
        try {
            if (isOutputEnabled && invocationId != null) {
                return kensaContext.endTestInvocation(
                    testClass,
                    testMethod,
                    TestContextHolder.testContext(),
                    invocationId,
                    exception,
                    System.currentTimeMillis()
                )
            }
            return null
        } finally {
            TestContextHolder.clearFromThread()
            ExpandableInvocationContextHolder.clearFromThread()
            RenderedValueInvocationContextHolder.clearFromThread()
        }
    }

    // Writing a skipped class forces the writer before any test has started,
    // so a run whose first class is @Disabled still settles the output dir at
    // that point, ahead of a later class's @BeforeAll configuration. That
    // ordering predates the run marker and is unchanged by it.
    fun skipClass(testClass: Class<*>, displayName: String) {
        if (!isOutputEnabled) return
        val container = kensaContext.createTestContainer(testClass, displayName)
        resultWriter.value.writeTest(container)
    }

    fun writeTestResult(container: TestContainer) {
        if (!isOutputEnabled) return
        resultWriter.value.writeTest(container)
    }

    val isFailingOnReportErrors: Boolean get() = isOutputEnabled && configuration.failOnReportErrors

    fun afterClass(container: TestContainer) {
        writeTestResult(container)
        if (!isFailingOnReportErrors) return
        ReportErrors.summaryOf(container)?.let { throw KensaException(it) }
    }

    fun writeAllResults() {
        if (!isOutputEnabled) return
        val containers = kensaContext.testContainers
        // No Kensa tests participated in this run - don't touch the output dir.
        // Accessing resultWriter.value here would force ResultWriter.init, which
        // recreates (wipes) the output dir and writes an empty report.
        if (containers.isEmpty()) return
        resultWriter.value.write(containers)
    }

    companion object {

        const val CONFIGURATION_PROVIDER_PROPERTY = "dev.kensa.ConfigurationProvider"

        private val currentInstance = AtomicReference<KensaLifecycleManager?>(null)

        fun current(): KensaLifecycleManager? = currentInstance.get()

        fun initialise(descriptor: FrameworkDescriptor): KensaLifecycleManager {
            val configuration = loadConfiguration()
            val parserCache = ParserCache()
            // Hoisted: shared between per-invocation rendering (TestInvocationFactory), parameter-fixture seeding and the cross-test aggregate (ResultWriter).
            val componentDiagramFactory = ComponentDiagramFactory()
            val methodParser = methodParser(configuration, parserCache, descriptor)
            val testInvocationFactory = testInvocationFactory(configuration, methodParser, componentDiagramFactory)
            val testContainerFactory = TestContainerFactory(
                descriptor.initialStateFor,
                descriptor.displayNameFor,
                descriptor.findTestMethods,
                testInvocationFactory,
                configuration,
                descriptor.tagsFor,
            )
            val kensaContext = KensaContext(testContainerFactory)
            val resultWriter = lazy { ResultWriter(configuration, componentDiagramFactory) }
            return KensaLifecycleManager(configuration, kensaContext, resultWriter, ParameterFixtureSeeder(methodParser))
                .also { currentInstance.set(it) }
        }

        private fun loadConfiguration(): Configuration {
            val providerClassName: String? = System.getProperty(CONFIGURATION_PROVIDER_PROPERTY)
            val provider: KensaConfigurationProvider = providerClassName?.let { loadConfigurationProvider(it) } ?: StaticKensaConfigurationProvider
            return provider()
        }

        @Suppress("UNCHECKED_CAST")
        private fun loadConfigurationProvider(className: String): KensaConfigurationProvider {
            val klass = Class.forName(className).kotlin
            if (!klass.isSubclassOf(KensaConfigurationProvider::class)) {
                throw IllegalArgumentException("The 'dev.kensa.ConfigurationProvider' property must point to a '${KensaConfigurationProvider::class.qualifiedName}'")
            }
            return with(klass as KClass<KensaConfigurationProvider>) {
                objectInstance ?: createInstance()
            }
        }

        private fun methodParser(configuration: Configuration, parserCache: ParserCache, descriptor: FrameworkDescriptor): MethodParser =
            MethodParser(
                parserCache,
                configuration,
                CompositeParserDelegate(
                    configuration.sourceCode,
                    listOf(
                        JavaParserDelegate(descriptor.isJavaClassTest, descriptor.isJavaInterfaceTest, configuration.antlrErrorListenerDisabled, configuration.antlrPredicationMode, configuration.sourceCode),
                        KotlinParserDelegate(descriptor.isKotlinTest, configuration.antlrErrorListenerDisabled, configuration.antlrPredicationMode, configuration.sourceCode),
                    )
                )
            )

        private fun testInvocationFactory(configuration: Configuration, methodParser: MethodParser, componentDiagramFactory: ComponentDiagramFactory): TestInvocationFactory =
            TestInvocationFactory(
                TestInvocationParser(configuration),
                methodParser,
                SequenceDiagramFactory({ configuration.sequenceDiagram.directivesSnapshot() }) { configuration.sequenceDiagram.primary.participant },
                componentDiagramFactory
            )
    }
}
