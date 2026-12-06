package dev.kensa.context

import dev.kensa.state.TestInvocation
import dev.kensa.state.TestMethodContainer
import dev.kensa.state.TestState
import dev.kensa.state.TestState.*
import java.lang.reflect.Method
import java.util.*

@dev.kensa.KensaInternalApi
class TestContainer(
    val testClass: Class<*>,
    val displayName: String,
    val methodContainers: Map<Method, TestMethodContainer>,
    val notes: String?,
    val issues: List<String>,
    val epics: List<String>,
    val tags: List<String>,
) {

    val orderedMethodContainers: List<TestMethodContainer> by lazy { methodContainers.values.sortedBy { it.indexInSource } }

    val state: TestState
        get() {
            val states = methodContainers.values.map { it.state }
            return when {
                states.any { it == Failed } -> Failed
                states.any { it == Passed } -> Passed
                states.all { it == Disabled } -> Disabled
                else -> NotExecuted
            }
        }

    fun <T> transform(transformer: (TestContainer) -> T): T = transformer(this)

    fun startTestInvocation(testInstance: Any, method: Method, arguments: List<Any?>, displayName: String, startTimeMs: Long, testContext: TestContext): UUID =
        methodContainers.getValue(method).startTestInvocation(testInstance, arguments, displayName, startTimeMs, testContext)

    fun endTestInvocation(method: Method, testContext: TestContext, testId: UUID, executionException: Throwable?, endTimeMs: Long): Pair<TestMethodContainer, TestInvocation> {
        val methodContainer = methodContainers.getValue(method)
        return methodContainer to methodContainer.endTestInvocationReturning(testContext, testId, executionException, endTimeMs)
    }
}