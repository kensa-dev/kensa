package dev.kensa.parse

import dev.kensa.RenderedValueStyle
import dev.kensa.sentence.TemplateSentence

internal data class Location(val lineNumber: Int, val linePosition: Int)

internal sealed class Event {

    object EnterMethod : Event()
    object ExitMethod : Event()
    object EnterBlock : Event()
    object ExitBlock : Event()
    object ExitStatement : Event()
    object ExitMethodInvocation : Event()
    object ExitExpression : Event()
    object EnterLambda : Event()
    object ExitLambda : Event()

    class MultilineString(val value: String) : Event()

    object EnterValueArgument : Event()
    object ExitValueArgument : Event()
    object EnterValueArguments : Event()
    object ExitValueArguments : Event()
    object EnterTypeArguments : Event()
    object ExitTypeArguments : Event()
}

internal sealed class LocatedEvent(val location: Location) : Event() {

    class EnterStatement(location: Location, val sourceText: String? = null) : LocatedEvent(location)
    class EnterBodyExpression(location: Location) : LocatedEvent(location)
    class EnterMethodInvocation(location: Location) : LocatedEvent(location)
    class EnterExpression(location: Location) : LocatedEvent(location)
    class IgnoreLines(location: Location, val count: Int) : LocatedEvent(location)

    sealed class PathExpression(location: Location, val name: String, val path: String) : LocatedEvent(location) {
        class FixturesExpression(location: Location, name: String, path: String) : PathExpression(location, name, path)
        class OutputsByNameExpression(location: Location, name: String, path: String) : PathExpression(location, name, path)
        class OutputsByKeyExpression(location: Location, key: String, path: String) : PathExpression(location, key, path)
        class ChainedCallExpression(location: Location, val type: Type, name: String, path: String) : PathExpression(location, name, path) {
            enum class Type {
                Method, Field, Parameter
            }
        }
        class ContainerChainExpression(location: Location, val type: ChainedCallExpression.Type, name: String, path: String) : PathExpression(location, name, path)
    }

    /**
     * A call to a registered `@`[dev.kensa.Fixture] factory function, e.g. `myFixture(p1)`. Carries the fixture
     * [key] (from the annotation) and the literal argument expression [argExpr] (e.g. `p1`), which the renderer
     * resolves per invocation to form the `(key, value)` identity of the seeded fixture.
     */
    class FixtureFactoryExpression(location: Location, val key: String, val argExpr: String, val path: String = "") : LocatedEvent(location)

    class Identifier(location: Location, val name: String) : LocatedEvent(location)

    class ConstantReference(location: Location, val name: String, val hint: String) : LocatedEvent(location)

    class Operator(location: Location, val text: String) : LocatedEvent(location)
    class Parameter(location: Location, val name: String) : LocatedEvent(location)
    class Method(location: Location, val name: String) : LocatedEvent(location)
    class Field(location: Location, val name: String) : LocatedEvent(location)
    class RenderedValue(location: Location, val name: String, val path: String = "") : LocatedEvent(location)
    class ExpandableSentence(location: Location, val name: String, val sentences: List<TemplateSentence>) : LocatedEvent(location)
    class ExpandableSentenceWithArguments(location: Location, val name: String, val sentences: List<TemplateSentence>) : LocatedEvent(location)
    class ExpandableValue(location: Location, val name: String, val style: RenderedValueStyle, val headers: List<String>) : LocatedEvent(location)
    class ExpandableValueWithArguments(location: Location, val name: String, val style: RenderedValueStyle, val headers: List<String>) : LocatedEvent(location)
    class Note(location: Location, val text: String): LocatedEvent(location)

    sealed class Literal(location: Location, val value: String) : LocatedEvent(location) {
        class NumberLiteral(location: Location, value: String) : Literal(location, value)
        class BooleanLiteral(location: Location, value: String) : Literal(location, value)
        class CharacterLiteral(location: Location, value: String) : Literal(location, value)
        class StringLiteral(location: Location, value: String) : Literal(location, value)
        class NullLiteral(location: Location) : Literal(location, value = "null")
    }
}