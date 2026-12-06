package dev.kensa.example

import dev.kensa.fixture.FixtureContainer
import dev.kensa.fixture.FixtureRegistry.registerFixtures
import dev.kensa.fixture.parameterFixture
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class KotlinWithReportErrorTest : KotlinExampleTest() {

    init {
        registerFixtures(UnseedableParameterFixtures)
    }

    @ParameterizedTest
    @ValueSource(strings = ["alice"])
    fun passesWithAReportError(unseedableSource: String) {
    }
}

object UnseedableParameterFixtures : FixtureContainer {
    val unseedable = parameterFixture("unseedable", from = "unseedableSource") { name: String -> derive(name) }

    private fun derive(name: String): String = throw IllegalStateException("cannot derive from $name")
}
