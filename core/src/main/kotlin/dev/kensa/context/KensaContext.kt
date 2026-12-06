package dev.kensa.context

import dev.kensa.state.TestInvocation
import dev.kensa.state.TestMethodContainer
import java.lang.reflect.Method
import java.util.*
import java.util.concurrent.ConcurrentHashMap

internal class KensaContext(private val testContainerFactory: TestContainerFactory) {

    private val _testContainers = ConcurrentHashMap<Class<*>, TestContainer>()
    val testContainers: List<TestContainer> get() = _testContainers.values.toList()

    fun createTestContainer(testClass: Class<*>, displayName: String): TestContainer =
        testContainerFactory.createFor(testClass, displayName).also { _testContainers.getOrPut(testClass) { it } }

    fun startTestInvocation(testInstance: Any, testClass: Class<*>, testMethod: Method, arguments: List<Any?>, displayName: String, startTimeMs: Long, testContext: TestContext): UUID =
        _testContainers.getValue(testClass).startTestInvocation(testInstance, testMethod, arguments, displayName, startTimeMs, testContext)

    fun endTestInvocation(testClass: Class<*>, testMethod: Method, testContext: TestContext, testId: UUID, executionException: Throwable?, endTimeMs: Long): Pair<TestMethodContainer, TestInvocation> =
        _testContainers.getValue(testClass).endTestInvocation(testMethod, testContext, testId, executionException, endTimeMs)
}