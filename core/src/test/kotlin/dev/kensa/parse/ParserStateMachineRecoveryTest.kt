package dev.kensa.parse

import dev.kensa.parse.Event.*
import dev.kensa.parse.LocatedEvent.EnterStatement
import dev.kensa.sentence.Dictionary
import dev.kensa.sentence.SentenceBuilder
import dev.kensa.sentence.TemplateToken.ErrorTemplateToken
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test

class ParserStateMachineRecoveryTest {

    private val location10 = Location(lineNumber = 10, linePosition = 4)
    private val location20 = Location(lineNumber = 20, linePosition = 4)
    private val location30 = Location(lineNumber = 30, linePosition = 4)

    private fun createSentenceBuilder(isNote: Boolean, location: Location): SentenceBuilder =
        SentenceBuilder(isNote, location, Dictionary(), tabSize = 4)

    private fun newStateMachine(declarationLine: Int = -1) = ParserStateMachine(declarationLine, ::createSentenceBuilder)

    @Test
    fun `failed statement produces error in parseErrors and error sentence`() {
        val sm = newStateMachine()

        sm.apply(EnterMethod)
        sm.apply(EnterStatement(location10))
        sm.apply(ExitBlock)
        sm.apply(ExitStatement)

        sm.parseErrors shouldHaveSize 1
        sm.parseErrors[0].lineNumber shouldBe 10

        sm.sentences shouldHaveSize 1
        val token = sm.sentences[0].tokens.single()
        val errorToken = token.shouldBeInstanceOf<ErrorTemplateToken>()
        errorToken.message shouldBe "Could not parse this statement"
        sm.sentences[0].lineNumber shouldBe 10
    }

    @Test
    fun `nested EnterStatement during skip increments depth correctly`() {
        val sm = newStateMachine()

        sm.apply(EnterMethod)
        sm.apply(EnterStatement(location10))
        sm.apply(ExitBlock) // bad transition → skipDepth = 1

        sm.apply(EnterStatement(location20))
        sm.apply(ExitStatement)

        sm.sentences shouldHaveSize 0

        sm.apply(ExitStatement)

        sm.parseErrors shouldHaveSize 1
        sm.sentences shouldHaveSize 1
        sm.sentences[0].tokens.single().shouldBeInstanceOf<ErrorTemplateToken>()
    }

    @Test
    fun `statements after failed statement parse normally`() {
        val sm = newStateMachine()

        sm.apply(EnterMethod)
        sm.apply(EnterBlock)

        sm.apply(EnterStatement(location10))
        sm.apply(ExitBlock) // bad transition → recovery
        sm.apply(ExitStatement) // recovery — state reset to TestBlock

        sm.apply(EnterStatement(location20))
        sm.apply(ExitStatement)

        sm.parseErrors shouldHaveSize 1
        sm.sentences shouldHaveSize 2
        sm.sentences[0].tokens.single().shouldBeInstanceOf<ErrorTemplateToken>()
        sm.sentences[1].tokens.none { it is ErrorTemplateToken } shouldBe true
        sm.sentences[1].lineNumber shouldBe 20
    }

    @Test
    fun `error between statements costs only the stray events`() {
        val sm = newStateMachine()

        with(sm) {
            apply(EnterMethod)
            apply(EnterBlock)
            apply(LocatedEvent.Identifier(location10, "x"))
            apply(LocatedEvent.Identifier(location10, "y"))

            apply(EnterStatement(location20))
            apply(LocatedEvent.Identifier(location20, "whenever"))
            apply(ExitStatement)

            apply(EnterStatement(location30))
            apply(LocatedEvent.Identifier(location30, "then"))
            apply(ExitStatement)
        }

        sm.parseErrors.shouldBeSingleton { it.lineNumber shouldBe 10 }
        sm.sentences.shouldHaveSize(3).should { sentences ->
            sentences[0].tokens.single().shouldBeInstanceOf<ErrorTemplateToken>()
            sentences[1].tokens.none { it is ErrorTemplateToken } shouldBe true
            sentences[2].tokens.none { it is ErrorTemplateToken } shouldBe true
        }
    }

    @Test
    fun `error with no statement location uses the declaration line`() {
        val sm = newStateMachine(7)

        with(sm) {
            apply(EnterMethod)
            apply(ExitBlock)
        }

        sm.parseErrors.shouldBeSingleton { it.lineNumber shouldBe 7 }
        sm.sentences.shouldBeSingleton { it.lineNumber shouldBe 7 }
    }
}
