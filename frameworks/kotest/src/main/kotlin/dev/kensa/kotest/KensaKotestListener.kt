@file:OptIn(dev.kensa.KensaInternalApi::class)

package dev.kensa.kotest

import dev.kensa.context.FrameworkDescriptor
import dev.kensa.context.KensaLifecycleManager
import dev.kensa.context.TestContainer
import dev.kensa.parse.kotlin.KotlinParser
import dev.kensa.parse.kotlin.findAnnotationNames
import dev.kensa.state.TestState.Disabled
import dev.kensa.state.TestState.NotExecuted
import dev.kensa.util.findTestMethods
import dev.kensa.util.hasAnnotation
import dev.kensa.util.normalisedPlatformName
import io.kotest.core.extensions.TestCaseExtension
import io.kotest.core.listeners.AfterProjectListener
import io.kotest.core.listeners.AfterSpecListener
import io.kotest.core.listeners.BeforeProjectListener
import io.kotest.core.listeners.BeforeSpecListener
import io.kotest.core.spec.Spec
import io.kotest.core.test.TestCase
import io.kotest.engine.test.TestResult
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * Kensa global listener for Kotest. Register via [io.kotest.core.config.AbstractProjectConfig]:
 *
 * ```kotlin
 * // io/kotest/provided/ProjectConfig.kt
 * object ProjectConfig : AbstractProjectConfig() {
 *     override val extensions = listOf(KensaKotestListener())
 * }
 * ```
 *
 * Uses [TestCaseExtension.intercept] to run each test inside its own Kensa test context, which
 * stays with the test when a suspending test changes thread.
 */
class KensaKotestListener :
    BeforeProjectListener,
    AfterProjectListener,
    BeforeSpecListener,
    AfterSpecListener,
    TestCaseExtension {

    private class SpecRun(val manager: KensaLifecycleManager, val instance: Spec, val container: TestContainer)

    private val runs = ConcurrentHashMap<String, SpecRun>()

    override suspend fun beforeProject() {
        KensaLifecycleManager.initialise(kotestDescriptor)
    }

    // Kotest's isolation modes run each further instance of a spec inside the first one's beforeSpec/afterSpec,
    // so the class is reported by the first. A run left by an earlier project has another manager.
    override suspend fun beforeSpec(spec: Spec) {
        val manager = KensaLifecycleManager.current() ?: return
        val testClass = spec::class.java
        if (runs[testClass.name]?.manager === manager) return
        manager.beforeClass(testClass, testClass.simpleName)?.let { container ->
            runs[testClass.name] = SpecRun(manager, spec, container)
        }
    }

    override suspend fun intercept(testCase: TestCase, execute: suspend (TestCase) -> TestResult): TestResult {
        val manager = KensaLifecycleManager.current() ?: return execute(testCase)
        val testClass = testCase.spec::class.java
        val method = testClass.findMethodForTestCase(testCase) ?: return execute(testCase)

        return withKensaContext({ manager.beforeTest(testClass, method) }) {
            val invocationId = manager.startInvocation(testCase.spec, testClass, method, emptyList(), testCase.name.name)
            manager.recording(testClass, method, invocationId) { execute(testCase) }
        }
    }

    override suspend fun afterSpec(spec: Spec) {
        val name = spec::class.java.name
        val run = runs[name]?.takeIf { it.instance === spec } ?: return
        runs.remove(name)
        run.manager.afterClass(run.container)
    }

    override suspend fun afterProject() {
        KensaLifecycleManager.current()?.writeAllResults()
    }

    private fun Class<*>.findMethodForTestCase(testCase: TestCase): Method? =
        findTestMethods { true }
            .firstOrNull { it.normalisedPlatformName == testCase.name.name }
}

private val kotestTestAnnotationNames = listOf("Test", "io.kotest.core.spec.style.AnnotationSpec.Test")

val kotestDescriptor = FrameworkDescriptor(
    findTestMethods = { cs ->
        cs.findTestMethods {
            it.hasAnnotation<io.kotest.core.spec.style.AnnotationSpec.Test>()
        }
    },
    initialStateFor = { md ->
        if (md.hasAnnotation<io.kotest.core.spec.style.AnnotationSpec.Ignore>()) Disabled else NotExecuted
    },
    displayNameFor = { _ -> null },
    isJavaClassTest = { _ -> false },
    isJavaInterfaceTest = { _ -> false },
    isKotlinTest = { context: KotlinParser.FunctionDeclarationContext ->
        context.findAnnotationNames().any { it in kotestTestAnnotationNames }
    },
    tagsFor = { element ->
        element.getAnnotation(io.kotest.core.annotation.Tags::class.java)
            ?.values
            ?.toList()
            ?.distinct()
            ?: emptyList()
    },
)
