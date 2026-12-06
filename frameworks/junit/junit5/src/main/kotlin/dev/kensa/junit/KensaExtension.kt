@file:OptIn(dev.kensa.KensaInternalApi::class)

package dev.kensa.junit

import dev.kensa.context.KensaLifecycleManager
import dev.kensa.context.TestContainer
import org.junit.jupiter.api.extension.*
import java.lang.reflect.Method
import java.util.*

class KensaExtension : Extension, BeforeAllCallback, BeforeEachCallback, AfterTestExecutionCallback, AfterAllCallback, InvocationInterceptor {

    override fun beforeAll(context: ExtensionContext) {
        val manager = context.manager
        manager.beforeClass(context.requiredTestClass, context.displayName)?.let { container ->
            context.kensaStore.put(TEST_CONTAINER_KEY, CloseableTestContainer(manager, container))
        }
    }

    override fun afterAll(context: ExtensionContext) {
        context.kensaStore.get(TEST_CONTAINER_KEY, CloseableTestContainer::class.java)?.finish()
    }

    override fun beforeEach(context: ExtensionContext) {
        context.manager.beforeTest(context.requiredTestClass, context.requiredTestMethod)
    }

    override fun interceptTestMethod(invocation: InvocationInterceptor.Invocation<Void>, invocationContext: ReflectiveInvocationContext<Method>, context: ExtensionContext) {
        startTestInvocation(context, invocationContext.arguments)
        invocation.proceed()
    }

    override fun interceptTestTemplateMethod(invocation: InvocationInterceptor.Invocation<Void>, invocationContext: ReflectiveInvocationContext<Method>, context: ExtensionContext) {
        startTestInvocation(context, invocationContext.arguments)
        invocation.proceed()
    }

    private fun startTestInvocation(context: ExtensionContext, arguments: List<Any?>) {
        context.kensaStore.put(
            TEST_INVOCATION_KEY,
            context.manager.startInvocation(
                context.requiredTestInstance,
                context.requiredTestClass,
                context.requiredTestMethod,
                arguments,
                context.displayName,
            )
        )
    }

    override fun afterTestExecution(context: ExtensionContext) {
        context.manager.endInvocation(
            context.requiredTestClass,
            context.requiredTestMethod,
            context.kensaStore.get(TEST_INVOCATION_KEY, UUID::class.java),
            context.executionException.orElse(null),
        )
    }

    companion object {
        const val CONFIGURATION_PROVIDER_PROPERTY = KensaLifecycleManager.CONFIGURATION_PROVIDER_PROPERTY

        private val kensaNamespace: ExtensionContext.Namespace = ExtensionContext.Namespace.create("dev", "kensa")

        private val ExtensionContext.kensaStore get() = getStore(kensaNamespace)

        @get:Synchronized
        private val ExtensionContext.manager: KensaLifecycleManager
            get() = root.kensaStore.getOrComputeIfAbsent(
                MANAGER_KEY,
                { _ -> KensaLifecycleManager.current() ?: KensaLifecycleManager.initialise(junit5Descriptor) },
                KensaLifecycleManager::class.java
            )

        private const val MANAGER_KEY = "KensaLifecycleManager"
        private const val TEST_CONTAINER_KEY = "TestContainer"
        private const val TEST_INVOCATION_KEY = "TestInvocation"
    }
}

// Use ExtensionContext.Store.CloseableResource (not java.io.Closeable) so the store invokes
// close() on JUnit Jupiter < 5.13. Jupiter 5.13 added AutoCloseable/Closeable support but
// Spring Boot 3.5.x pins Jupiter to 5.12, where only CloseableResource is honoured.
@Suppress("DEPRECATION")
private class CloseableTestContainer(private val manager: KensaLifecycleManager, val container: TestContainer) : ExtensionContext.Store.CloseableResource {
    private var written = false

    fun finish() {
        if (!manager.isFailingOnReportErrors || written) return
        written = true
        manager.afterClass(container)
    }

    override fun close() {
        if (written) return
        written = true
        manager.writeTestResult(container)
    }
}
