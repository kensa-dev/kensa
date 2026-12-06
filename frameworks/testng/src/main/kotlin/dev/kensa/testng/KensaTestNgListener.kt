@file:OptIn(dev.kensa.KensaInternalApi::class)

package dev.kensa.testng

import dev.kensa.KensaException
import dev.kensa.context.KensaLifecycleManager
import dev.kensa.context.TestContainer
import org.testng.IClassListener
import org.testng.IInvokedMethod
import org.testng.IInvokedMethodListener
import org.testng.ISuiteListener
import org.testng.ITestClass
import org.testng.ITestContext
import org.testng.ITestListener
import org.testng.ITestResult
import org.testng.ISuite
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class KensaTestNgListener : ITestListener, IClassListener, ISuiteListener, IInvokedMethodListener {

    private val containers = ConcurrentHashMap<Class<*>, TestContainer>()
    private val currentInvocationId = ThreadLocal<UUID?>()

    // ISuiteListener

    override fun onStart(suite: ISuite) {
        KensaLifecycleManager.initialise(testNgDescriptor)
    }

    override fun onFinish(suite: ISuite) {
        KensaLifecycleManager.current()?.writeAllResults()
    }

    // IClassListener

    override fun onBeforeClass(testClass: ITestClass) {
        val manager = KensaLifecycleManager.current() ?: return
        val realClass = testClass.realClass
        manager.beforeClass(realClass, realClass.simpleName)?.let { container ->
            containers[realClass] = container
        }
    }

    override fun onAfterClass(testClass: ITestClass) {
        val container = containers.remove(testClass.realClass) ?: return
        KensaLifecycleManager.current()?.writeTestResult(container)
    }

    // Kensa ends an invocation in ITestListener, after TestNG has settled the result, so with
    // failOnReportErrors on a passing test is ended here instead, while its status can still change.
    override fun afterInvocation(method: IInvokedMethod, testResult: ITestResult) {
        if (!method.isTestMethod || testResult.status != ITestResult.SUCCESS) return
        val manager = KensaLifecycleManager.current() ?: return
        if (!manager.isFailingOnReportErrors) return
        val message = manager.endInvocationReportingErrors(
            testResult.testClass.realClass,
            testResult.method.constructorOrMethod.method,
            currentInvocationId.get(),
            null,
        )
        currentInvocationId.remove()
        testResult.setAttribute(INVOCATION_ENDED, true)
        message?.let {
            testResult.throwable = KensaException(it)
            testResult.status = ITestResult.FAILURE
        }
    }

    // ITestListener

    override fun onTestStart(result: ITestResult) {
        val manager = KensaLifecycleManager.current() ?: return
        val testClass = result.testClass.realClass
        val method = result.method.constructorOrMethod.method
        manager.beforeTest(testClass, method)
        currentInvocationId.set(
            manager.startInvocation(
                result.instance,
                testClass,
                method,
                result.parameters.toList(),
                result.name,
            )
        )
    }

    override fun onTestSuccess(result: ITestResult) = endInvocation(result, null)

    override fun onTestFailure(result: ITestResult) = endInvocation(result, result.throwable)

    override fun onTestSkipped(result: ITestResult) = endInvocation(result, null)

    override fun onTestFailedButWithinSuccessPercentage(result: ITestResult) = endInvocation(result, result.throwable)

    override fun onStart(context: ITestContext) = Unit

    override fun onFinish(context: ITestContext) = Unit

    private fun endInvocation(result: ITestResult, exception: Throwable?) {
        if (result.getAttribute(INVOCATION_ENDED) == true) return
        val manager = KensaLifecycleManager.current() ?: return
        manager.endInvocation(
            result.testClass.realClass,
            result.method.constructorOrMethod.method,
            currentInvocationId.get(),
            exception,
        )
        currentInvocationId.remove()
    }

    private companion object {
        const val INVOCATION_ENDED = "dev.kensa.invocationEnded"
    }
}
