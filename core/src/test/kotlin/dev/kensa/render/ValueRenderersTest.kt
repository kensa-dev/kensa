package dev.kensa.render

import dev.kensa.example.SomeJavaInterface
import dev.kensa.example.SomeJavaSubClass
import dev.kensa.example.SomeJavaSuperClass
import dev.kensa.example.SomeKotlinInterface
import dev.kensa.example.SomeKotlinSubClass
import dev.kensa.example.SomeKotlinSuperClass
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
internal class ValueRenderersTest {
    private lateinit var renderers: Renderers

    @BeforeEach
    internal fun setUp() {
        renderers = Renderers()
    }

    @Test
    internal fun `handles null`() {
        renderers.renderValue(null) shouldBe "null"
    }

    @Test
    internal fun `defaults to object renderer if no specific renderer exists`() {
        renderers.renderValue(100) shouldBe "100"
    }

    @Test
    internal fun `can find value renderer for simple kotlin type`() {
        renderers.addValueRenderer(Int::class) { value -> "<$value>" }
        renderers.addValueRenderer(Boolean::class) { value -> "<<$value>>" }

        renderers.renderValue(100) shouldBe "<100>"
        renderers.renderValue(true) shouldBe "<<true>>"
    }

    @Test
    internal fun `can find value renderer for simple java type`() {
        renderers.addValueRenderer(Integer::class.java) { value -> "<$value>" }
        renderers.addValueRenderer(java.lang.Boolean::class.java) { value -> "<<$value>>" }

        renderers.renderValue(100) shouldBe "<100>"
        renderers.renderValue(true) shouldBe "<<true>>"
    }

    @Test
    internal fun `can find value renderer for kotlin object specified by interface`() {
        renderers.addValueRenderer(SomeKotlinInterface::class) { value -> "<${value.renderMe()}>" }

        renderers.renderValue(SomeKotlinSubClass(field1 = "foo")) shouldBe "<foo>"
    }

    @Test
    internal fun `can find value renderer for java object specified by interface`() {
        renderers.addValueRenderer(SomeJavaInterface::class) { value -> "<${value.renderMe()}>" }

        renderers.renderValue(SomeJavaSubClass(10, "foo")) shouldBe "<foo>"
    }

    @Test
    internal fun `can find value renderer for kotlin object specified by superclass`() {
        renderers.addValueRenderer(SomeKotlinSuperClass::class) { value -> "<${value.superRenderMe()}>" }

        renderers.renderValue(SomeKotlinSubClass(666, "")) shouldBe "<666>"
    }

    @Test
    internal fun `can find renderer for java object specified by superclass`() {
        renderers.addValueRenderer(SomeJavaSuperClass::class) { value -> "<${value.superRenderMe()}>" }

        renderers.renderValue(SomeJavaSubClass(666, "")) shouldBe "<666>"
    }

    @Test
    fun `can render a list using default list renderer`() {
        val list = listOf("1", "2", "3", "4", "5", null)

        renderers.addValueRenderer(String::class) { value -> "<$value>" }

        renderers.renderValue(list) shouldBe "[<1>, <2>, <3>, <4>, <5>, null]"
    }

    @Test
    fun `can render a list using default list renderer with custom format`() {
        val list = listOf("1", "2", "3", "4", "5")

        renderers.setListRendererFormat(ListRendererFormat(",", "(", ")"))
        renderers.addValueRenderer(String::class) { value -> "<$value>" }

        renderers.renderValue(list) shouldBe "(<1>,<2>,<3>,<4>,<5>)"
    }

    @Test
    fun `can render a list using custom list renderer`() {
        val list = listOf("1", "2", "3", "4", "5")

        renderers.setListRenderer { theList -> theList.joinToString { "*$it*" } }
        renderers.addValueRenderer(String::class) { value -> "<$value>" }

        renderers.renderValue(list) shouldBe "*1*, *2*, *3*, *4*, *5*"
    }

    @Test
    internal fun `uses most specific value renderer when multiple value renderers for kotlin hierarchy specified`() {
        with(renderers) {
            addValueRenderer(SomeKotlinSuperClass::class) { value -> "<${value.superRenderMe()}>" }
            addValueRenderer(SomeKotlinSubClass::class) { value -> "<<<${value.renderMe()}>>>" }
            addValueRenderer(SomeKotlinInterface::class) { value -> "<<$value>>" }

            renderValue(SomeKotlinSubClass(10, "boo")) shouldBe "<<<boo>>>"
        }
    }

    @Test
    internal fun `uses most specific value renderer when multiple value renderers for java hierarchy specified`() {
        with(renderers) {
            addValueRenderer(SomeJavaSuperClass::class) { value -> "<${value.superRenderMe()}>" }
            addValueRenderer(SomeJavaSubClass::class) { value -> "<<<${value.renderMe()}>>>" }
            addValueRenderer(SomeJavaInterface::class) { value -> "<<$value>>" }

            renderValue(SomeJavaSubClass(10, "boo")) shouldBe "<<<boo>>>"
        }
    }

    @Test
    internal fun `renders kotlin lambda as functional interface name instead of default object string`() {
        val builder: (String) -> String = { "$it!" }

        renderers.renderValue(builder) shouldBe "Function1"
    }

    @Test
    internal fun `renders java lambda as functional interface name`() {
        val supplier = java.util.function.Supplier { "hello" }

        renderers.renderValue(supplier) shouldBe "Supplier"
    }

    @Test
    internal fun `registered value renderer still wins over lambda default`() {
        renderers.addValueRenderer(java.util.function.Supplier::class) { "<supplied>" }

        renderers.renderValue(java.util.function.Supplier { "hello" }) shouldBe "<supplied>"
    }

    @Test
    internal fun `a JDK supertype unknown to Kotlin does not replace a more specific renderer`() {
        renderers.addValueRenderer(java.lang.constant.Constable::class) { "<constable>" }
        renderers.addValueRenderer(String::class) { "<string>" }

        renderers.renderValue("x") shouldBe "<string>"
        renderers.renderValue(1) shouldBe "1"
    }

    @Test
    internal fun `renders arrays like lists`() {
        renderers.renderValue(arrayOf("a" to "b")) shouldBe renderers.renderValue(listOf("a" to "b"))
        renderers.renderValue(arrayOf("x", "y")) shouldBe "[x, y]"
        renderers.renderValue(intArrayOf(1, 2, 3)) shouldBe "[1, 2, 3]"
        renderers.renderValue(booleanArrayOf(true)) shouldBe "[true]"
        renderers.renderValue(emptyArray<String>()) shouldBe "[]"
        renderers.renderValue(arrayOf(arrayOf("a"), arrayOf("b"))) shouldBe "[[a], [b]]"
    }

    @Test
    internal fun `applies registered value renderers to array elements`() {
        renderers.addValueRenderer(Int::class) { value -> "<$value>" }

        renderers.renderValue(arrayOf(1, 2)) shouldBe "[<1>, <2>]"
        renderers.renderValue(intArrayOf(1, 2)) shouldBe "[<1>, <2>]"
    }
}