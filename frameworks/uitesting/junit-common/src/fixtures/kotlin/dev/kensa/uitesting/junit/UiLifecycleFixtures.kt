package dev.kensa.uitesting.junit

import dev.kensa.context.TestContext
import dev.kensa.context.TestContextHolder
import dev.kensa.junit.KensaTest
import dev.kensa.uitesting.BrowserDriver
import dev.kensa.uitesting.UserStub
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.ParameterContext
import org.junit.jupiter.api.extension.ParameterResolver
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.util.concurrent.CopyOnWriteArrayList

object Events {
    val log = CopyOnWriteArrayList<String>()
    val contexts = CopyOnWriteArrayList<TestContext>()
    val drivers = CopyOnWriteArrayList<FakeDriver>()
    val appContexts = CopyOnWriteArrayList<AppContext>()

    fun reset() {
        log.clear()
        contexts.clear()
        drivers.clear()
        appContexts.clear()
    }
}

class FakeDriver(private val quitFailure: Boolean = false) : BrowserDriver {
    var quitCount = 0
        private set

    override fun takeScreenshot(): ByteArray = byteArrayOf(1, 2, 3)

    override fun quit() {
        quitCount++
        Events.log += "quit"
        if (quitFailure) error("quit failed")
    }
}

class FakeUser(driver: FakeDriver) : UserStub<FakeDriver>(driver) {
    fun looksAround(label: String) = screenshot(label)
}

abstract class FakeUiTest(private val quitFailure: Boolean = false) : KensaUiTest<FakeDriver, FakeUser>() {
    override fun createDriver(): FakeDriver = FakeDriver(quitFailure).also {
        Events.drivers += it
        Events.log += "createDriver"
    }

    override fun createUser(driver: FakeDriver): FakeUser = FakeUser(driver).also { Events.log += "createUser" }
}

class TwoTestsFixture : FakeUiTest() {
    @Test
    fun first() {
        Events.log += "test"
    }

    @Test
    fun second() {
        Events.log += "test"
    }
}

class ParameterisedFixture : FakeUiTest() {
    @ParameterizedTest
    @MethodSource("values")
    fun parameterised(value: Int) {
        Events.log += "test:$value"
    }

    companion object {
        @JvmStatic
        fun values() = listOf(1, 2, 3)
    }
}

class ThrowingQuitFixture : FakeUiTest(quitFailure = true) {
    @Test
    fun passes() {
        Events.log += "test"
    }
}

class BeforeEachFixture : FakeUiTest() {
    @BeforeEach
    fun setUp() {
        Events.log += "beforeEach:userAvailable=${theUser::class.simpleName}"
    }

    @Test
    fun usesTheUser() {
        Events.log += "test"
    }
}

class ExplicitScreenshotsFixture : FakeUiTest() {
    @Test
    fun takesScreenshots() {
        Events.contexts += TestContextHolder.testContext()
        theUser.looksAround("first")
        theUser.looksAround("second")
    }
}

class FailingFixture : FakeUiTest() {
    @Test
    fun fails() {
        Events.contexts += TestContextHolder.testContext()
        throw AssertionError("boom")
    }
}

class AppContext

class UserExtension : ParameterResolver, BeforeEachCallback {
    override fun supportsParameter(parameterContext: ParameterContext, extensionContext: ExtensionContext): Boolean =
        parameterContext.parameter.type == AppContext::class.java

    override fun resolveParameter(parameterContext: ParameterContext, extensionContext: ExtensionContext): Any =
        extensionContext.root.getStore(NAMESPACE).getOrComputeIfAbsent("app-context", { AppContext() }, AppContext::class.java)!!

    override fun beforeEach(context: ExtensionContext) {
        val instance = context.requiredTestInstance as AppUiBase
        Events.log += "userExtension.beforeEach:userInstalled=${instance.userInstalled()}:testContextBound=${TestContextHolder.testContextOrNull() != null}"
    }

    private companion object {
        val NAMESPACE: ExtensionContext.Namespace = ExtensionContext.Namespace.create("app-user-extension")
    }
}

@ExtendWith(UserExtension::class)
interface AppUser : KensaTest

abstract class AppUiBase(val appContext: AppContext) : KensaUiTest<FakeDriver, FakeUser>(), AppUser {
    init {
        Events.appContexts += appContext
        Events.log += "constructor"
    }

    override fun createDriver(): FakeDriver = FakeDriver().also { Events.log += "createDriver" }

    override fun createUser(driver: FakeDriver): FakeUser = FakeUser(driver).also { Events.log += "createUser" }

    fun userInstalled(): Boolean = runCatching { theUser }.isSuccess
}

class AppUiFixture(appContext: AppContext) : AppUiBase(appContext) {
    @Test
    fun first() {
        Events.log += "test"
    }

    @Test
    fun second() {
        Events.log += "test"
    }
}
