package dev.kensa.parse

import dev.kensa.example.KotlinWithThrowingMembers
import dev.kensa.util.MemberFailures
import dev.kensa.util.allProperties
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import org.junit.jupiter.api.Test

class ThrowingMemberDescriptorTest {

    private val instance = KotlinWithThrowingMembers()

    private fun propertyDescriptor(name: String) =
        ElementDescriptor.forProperty(KotlinWithThrowingMembers::class.java.allProperties.single { it.name == name })

    private fun failuresFrom(block: () -> Any?): List<Pair<String, String?>> {
        val failures = mutableListOf<Pair<String, String?>>()
        MemberFailures.reportTo({ member, cause -> failures += member to cause.message }) { block() }
        return failures
    }

    @Test
    fun `a throwing getter resolves to null with nobody listening`() {
        propertyDescriptor("brokenProperty").resolveValue(instance).shouldBeNull()
    }

    @Test
    fun `an unset public lateinit property is not reported`() {
        failuresFrom { propertyDescriptor("unsetPublic").resolveValue(instance) }.shouldBeEmpty()
    }

    @Test
    fun `an unset private lateinit property is not reported`() {
        failuresFrom { propertyDescriptor("unsetPrivate").resolveValue(instance) }.shouldBeEmpty()
    }

    @Test
    fun `reports from nested listeners go to the innermost and the outer is restored`() {
        val outer = mutableListOf<String>()
        val inner = mutableListOf<String>()

        MemberFailures.reportTo({ member, _ -> outer += member }) {
            MemberFailures.reportTo({ member, _ -> inner += member }) { MemberFailures.report("inner", IllegalStateException()) }
            MemberFailures.report("outer", IllegalStateException())
        }

        inner shouldContainExactly listOf("inner")
        outer shouldContainExactly listOf("outer")
    }
}
