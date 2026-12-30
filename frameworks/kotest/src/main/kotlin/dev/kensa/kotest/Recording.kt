@file:OptIn(dev.kensa.KensaInternalApi::class)

package dev.kensa.kotest

import dev.kensa.context.KensaLifecycleManager
import dev.kensa.context.kensaThreadContextElement
import io.kotest.engine.test.TestResult
import kotlinx.coroutines.withContext
import java.lang.reflect.Method
import java.util.UUID
import kotlin.coroutines.EmptyCoroutineContext

internal suspend fun <T> withKensaContext(bindToThread: () -> Unit, block: suspend () -> T): T {
    // Kotest can start a test on a thread where another is blocked in runBlocking, so what was bound there goes back.
    val previous = kensaThreadContextElement()
    val element = try {
        bindToThread()
        kensaThreadContextElement()
    } finally {
        previous.updateThreadContext(EmptyCoroutineContext)
    }
    return withContext(element) { block() }
}

internal suspend fun KensaLifecycleManager.recording(testClass: Class<*>, method: Method, invocationId: UUID?, execute: suspend () -> TestResult): TestResult {
    val result = try {
        execute()
    } catch (t: Throwable) {
        endInvocation(testClass, method, invocationId, t)
        throw t
    }
    endInvocation(testClass, method, invocationId, result.errorOrNull)
    return result
}
