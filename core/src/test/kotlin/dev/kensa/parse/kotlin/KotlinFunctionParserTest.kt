package dev.kensa.parse.kotlin

import dev.kensa.Configuration
import dev.kensa.context.ExpandableInvocationContext
import dev.kensa.context.ExpandableInvocationContextHolder
import dev.kensa.example.*
import dev.kensa.parse.CompositeParserDelegate
import dev.kensa.parse.ElementDescriptor.*
import dev.kensa.parse.MethodParser
import dev.kensa.parse.ParsedExpandableMethod
import dev.kensa.parse.ParsedMethod
import dev.kensa.parse.ParserCache
import dev.kensa.sentence.ProtectedPhrase
import dev.kensa.sentence.TemplateSentence
import dev.kensa.sentence.TemplateToken
import dev.kensa.sentence.TemplateToken.RenderedValueToken
import dev.kensa.sentence.TemplateToken.Type.*
import dev.kensa.sentence.asTemplateToken
import dev.kensa.util.findMethod
import io.kotest.assertions.asClue
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.collections.shouldBeEmpty
import dev.kensa.sentence.TemplateToken.ExpandableTemplateToken
import dev.kensa.sentence.TemplateToken.ExpandableValueTemplateToken
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.*
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import kotlin.collections.mapIndexed
import kotlin.io.path.Path

internal class KotlinFunctionParserTest {

    private val configuration = Configuration()

    @BeforeEach
    internal fun setUp() {
        configuration.apply {
            sourceLocations = listOf(Path("src/example/kotlin"))
            protectedPhrases(
                ProtectedPhrase("House"),
                ProtectedPhrase("City"),
                ProtectedPhrase("Bus"),
                ProtectedPhrase("Dish"),
                ProtectedPhrase("Box"),
                ProtectedPhrase("Toy"),
            )
        }
    }

    @Nested
    inner class ProtectedPhrases {

        @Test
        fun `recognises various protected phrases`() {
            val functionName = "protectedPhrasesTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val method = KotlinWithProtectedPhrases::class.java.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentences = listOf(
                TemplateSentence(listOf(Word.asTemplateToken("there"), Word.asTemplateToken("are"), ProtectedPhrase.asTemplateToken("Houses"), Word.asTemplateToken("in"), Word.asTemplateToken("this"), Word.asTemplateToken("street"))),
                TemplateSentence(listOf(Word.asTemplateToken("there"), Word.asTemplateToken("is"), Word.asTemplateToken("a"), ProtectedPhrase.asTemplateToken("House"), Word.asTemplateToken("in"), Word.asTemplateToken("this"), Word.asTemplateToken("street"))),
                TemplateSentence(listOf(Word.asTemplateToken("there"), Word.asTemplateToken("are"), ProtectedPhrase.asTemplateToken("Houses"), Word.asTemplateToken("in"), Word.asTemplateToken("the"), ProtectedPhrase.asTemplateToken("Cities"))),
                TemplateSentence(listOf(Word.asTemplateToken("the"), ProtectedPhrase.asTemplateToken("House"), Word.asTemplateToken("sits"), Word.asTemplateToken("in"), Word.asTemplateToken("the"), ProtectedPhrase.asTemplateToken("City"))),
                TemplateSentence(listOf(Word.asTemplateToken("i"), Word.asTemplateToken("missed"), Word.asTemplateToken("the"), ProtectedPhrase.asTemplateToken("Bus"))),
                TemplateSentence(listOf(Word.asTemplateToken("global"), ProtectedPhrase.asTemplateToken("City"), Word.asTemplateToken("stats"))),
                TemplateSentence(listOf(Word.asTemplateToken("the"), ProtectedPhrase.asTemplateToken("City"), Word.asTemplateToken("of"), Word.asTemplateToken("lights"), Word.asTemplateToken("is"), Word.asTemplateToken("unlike"), Word.asTemplateToken("other"), ProtectedPhrase.asTemplateToken("Cities"))),
                TemplateSentence(listOf(Word.asTemplateToken("a"), Word.asTemplateToken("tasty"), ProtectedPhrase.asTemplateToken("Dish"))),
                TemplateSentence(listOf(Word.asTemplateToken("a"), ProtectedPhrase.asTemplateToken("Box"), Word.asTemplateToken("of"), Word.asTemplateToken("chocolates"))),
                TemplateSentence(
                    listOf(
                        Word.asTemplateToken("wash"),
                        Word.asTemplateToken("the"),
                        ProtectedPhrase.asTemplateToken("Dishes"),
                        Word.asTemplateToken("and"),
                        Word.asTemplateToken("open"),
                        Word.asTemplateToken("the"),
                        ProtectedPhrase.asTemplateToken("Box"),
                        Word.asTemplateToken("of"),
                        ProtectedPhrase.asTemplateToken("Boxes")
                    )
                ),
                TemplateSentence(listOf(Word.asTemplateToken("a"), ProtectedPhrase.asTemplateToken("Toy"), Word.asTemplateToken("car"))),
                TemplateSentence(listOf(Word.asTemplateToken("the"), Word.asTemplateToken("kids"), Word.asTemplateToken("shared"), Word.asTemplateToken("their"), ProtectedPhrase.asTemplateToken("Toys"))),
            )

            parsedMethod.sentences.forEachIndexed { index, sentence ->
                sentence.tokens shouldBe expectedSentences[index].tokens
            }
        }
    }

    @Nested
    inner class Literals {

        @Test
        fun `recognises various literals`() {
            val functionName = "literalTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val method = KotlinWithVariousLiterals::class.java.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentences = listOf(
                TemplateSentence(listOf(Word.asTemplateToken("assert"), Word.asTemplateToken("that"), Word.asTemplateToken("the"), Word.asTemplateToken("null"), Word.asTemplateToken("result"), Word.asTemplateToken("is"), Word.asTemplateToken("equal"), Word.asTemplateToken("to"), NullLiteral.asTemplateToken("null"))),
                TemplateSentence(listOf(Word.asTemplateToken("assert"), Word.asTemplateToken("that"), Word.asTemplateToken("the"), Word.asTemplateToken("hex"), Word.asTemplateToken("result"), Word.asTemplateToken("is"), Word.asTemplateToken("equal"), Word.asTemplateToken("to"), NumberLiteral.asTemplateToken("0x123"))),
                TemplateSentence(
                    listOf(
                        Word.asTemplateToken("assert"),
                        Word.asTemplateToken("that"),
                        Word.asTemplateToken("the"),
                        Word.asTemplateToken("boolean"),
                        Word.asTemplateToken("result"),
                        Word.asTemplateToken("is"),
                        Word.asTemplateToken("equal"),
                        Word.asTemplateToken("to"),
                        BooleanLiteral.asTemplateToken("true")
                    )
                ),
                TemplateSentence(
                    listOf(
                        Word.asTemplateToken("assert"),
                        Word.asTemplateToken("that"),
                        Word.asTemplateToken("the"),
                        Word.asTemplateToken("character"),
                        Word.asTemplateToken("result"),
                        Word.asTemplateToken("is"),
                        Word.asTemplateToken("equal"),
                        Word.asTemplateToken("to"),
                        CharacterLiteral.asTemplateToken("a")
                    )
                )
            )

            parsedMethod.sentences.forEachIndexed { index, sentence ->
                sentence.tokens shouldBe expectedSentences[index].tokens
            }
        }

    }

    @Nested
    inner class StringInterpolation {

        @ParameterizedTest
        @ValueSource(strings = [
            "lineStringReferenceTest",
            "simpleLineStringExpressionTest",
        ])
        fun `recognises simple variable references and expressions in line strings`(functionName: String) {
            val parser = createParserFor(aFunctionNamed(functionName))

            val method = KotlinWithStringInterpolation::class.java.findMethod(functionName, java.lang.String::class.java, java.lang.String::class.java, java.lang.String::class.java)
            val parsedMethod = parser.parse(method)

            val commonTokens = listOf(
                "assert",
                "that",
                "the",
                "string",
                "result",
                "is",
                "equal",
                "to",
            )
                .map(Word::asTemplateToken)
                .toTypedArray()

            val expectedSentences = listOf(
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    Word.asTemplateToken("simple"),
                    Word.asTemplateToken("field"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    FieldValue.asTemplateToken("renderedSimpleField:"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    FieldValue.asTemplateToken("highlightedSimpleField:"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    ExpandableValueTemplateToken(
                        template = "expandable Simple Field",
                        types = setOf(Expandable),
                        name = "expandableSimpleField",
                    ),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    Word.asTemplateToken("normal"),
                    Word.asTemplateToken("param"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    ParameterValue.asTemplateToken("renderedParam:"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    ParameterValue.asTemplateToken("highlightedParam:"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    Word.asTemplateToken("STRING_CONSTANT"),
                    StringLiteral.asTemplateToken(" four"),
                )),
            )

            parsedMethod.sentences.shouldBeTheSameAs(expectedSentences)
        }

        @ParameterizedTest
        @MethodSource("dev.kensa.parse.kotlin.KotlinFunctionParserTest#rawStrings")
        fun `renders the text of a raw string`(functionName: String, expected: List<TemplateToken>) {
            val parsedMethod = createParserFor(aFunctionNamed(functionName)).parse(KotlinWithRawStrings::class.java.findMethod(functionName))

            parsedMethod.parseErrors.shouldBeEmpty()
            parsedMethod.sentences.single().tokens.drop(3).filterNot { NewLine in it.types || Indent in it.types } shouldBe expected
        }

        @Test
        fun `keeps a line of a raw string together when it has a reference`() {
            val functionName = "referenceOnItsOwnLine"
            val parsedMethod = createParserFor(aFunctionNamed(functionName)).parse(KotlinWithRawStrings::class.java.findMethod(functionName))

            val tokens = parsedMethod.sentences.single().tokens
            tokens.indices.filter { NewLine in tokens[it].types } shouldBe listOf(3)
        }

        @Test
        fun `renders a reference in a multi-line string as it does the same name in braces`() {
            val functionName = "multiLineStringReferenceTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val (reference, expression) = parser.parse(KotlinWithStringInterpolation::class.java.findMethod(functionName)).sentences

            reference.tokens shouldContain FieldValue.asTemplateToken("renderedSimpleField:")
            reference.tokens shouldBe expression.tokens
        }

        @Test
        fun `recognises method calls in expressions in line strings`() {
            val functionName = "methodCallsInLineStringExpressionTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val method = KotlinWithStringInterpolation::class.java.findMethod(functionName, java.lang.String::class.java, java.lang.String::class.java, java.lang.String::class.java)
            val parsedMethod = parser.parse(method)

            val commonTokens = arrayOf(
                Word.asTemplateToken("assert"),
                Word.asTemplateToken("that"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("string"),
                Word.asTemplateToken("result"),
                Word.asTemplateToken("is"),
                Word.asTemplateToken("equal"),
                Word.asTemplateToken("to")
            )

            val expectedSentences = listOf(
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    Word.asTemplateToken("simple"),
                    Word.asTemplateToken("function"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    ExpandableValueTemplateToken(
                        "expandable Simple Function",
                        types = setOf(Expandable),
                        name="expandableSimpleFunction",
                    ),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    RenderedValueToken("renderedSimpleFunction"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    ExpandableTemplateToken(
                        "expandable Sentence",
                        types = setOf(Expandable),
                        name="expandableSentence",
                        expandableTokens = listOf("assert that simple field is equal to simple field".split(" ").map(Word::asTemplateToken))
                    ),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    FixturesValue.asTemplateToken("myFixtureFx:"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    OutputsValueByName.asTemplateToken("myCapturedOutputCo:"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    OutputsValueByName.asTemplateToken("myCapturedOutputCo:"),
                    StringLiteral.asTemplateToken(" four"),
                )),
            )

            parsedMethod.sentences.shouldBeTheSameAs(expectedSentences)
        }

        @Test
        fun `recognises chained method calls in expressions in line strings`() {
            val functionName = "chainedMethodCallsInLineStringExpressionTest"
            val expectedSuffix = "toString()"
            val parser = createParserFor(aFunctionNamed(functionName))

            val method = KotlinWithStringInterpolation::class.java.findMethod(functionName, java.lang.String::class.java, java.lang.String::class.java, java.lang.String::class.java)
            val parsedMethod = parser.parse(method)

            val commonTokens = arrayOf(
                Word.asTemplateToken("assert"),
                Word.asTemplateToken("that"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("string"),
                Word.asTemplateToken("result"),
                Word.asTemplateToken("is"),
                Word.asTemplateToken("equal"),
                Word.asTemplateToken("to")
            )

            val expectedSentences = listOf(
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    Word.asTemplateToken("simple"),
                    Word.asTemplateToken("function"),
                    Word.asTemplateToken("to"),
                    Word.asTemplateToken("string"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    ExpandableValueTemplateToken(
                        "expandable Simple Function",
                        types = setOf(Expandable),
                        name="expandableSimpleFunction",
                    ),
                    Word.asTemplateToken("to"),
                    Word.asTemplateToken("string"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    MethodValue.asTemplateToken("renderedSimpleFunction:toString()"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    ExpandableTemplateToken(
                        "expandable Sentence",
                        types = setOf(Expandable),
                        name="expandableSentence",
                        expandableTokens = listOf("assert that simple field is equal to simple field".split(" ").map(Word::asTemplateToken))
                    ),
                    Word.asTemplateToken("to"),
                    Word.asTemplateToken("string"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    FixturesValue.asTemplateToken("myFixtureFx:$expectedSuffix"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    OutputsValueByName.asTemplateToken("myCapturedOutputCo:$expectedSuffix"),
                    StringLiteral.asTemplateToken(" four"),
                )),
                TemplateSentence(listOf(
                    *commonTokens,
                    StringLiteral.asTemplateToken("one "),
                    OutputsValueByName.asTemplateToken("myCapturedOutputCo:$expectedSuffix"),
                    StringLiteral.asTemplateToken(" four"),
                )),
            )

            parsedMethod.sentences.shouldBeTheSameAs(expectedSentences)
        }
    }

    @Nested
    inner class Notes {

        @Test
        fun `recognises valid notes`() {
            val functionName = "notesTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val method = KotlinWithNotes::class.java.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentences = listOf(
                TemplateSentence(
                    listOf(
                        Note.asTemplateToken("Note before Given")
                    )
                ),
                TemplateSentence(
                    listOf(
                        Keyword.asTemplateToken("Given"),
                        Note.asTemplateToken("Note after closing brace")
                    )
                ),
                TemplateSentence(
                    listOf(
                        Note.asTemplateToken("Note before When")
                    )
                ),
                TemplateSentence(
                    listOf(
                        Keyword.asTemplateToken("When")
                    )
                ),
                TemplateSentence(
                    listOf(
                        Note.asTemplateToken("Note before Then")
                    )
                ),
                TemplateSentence(
                    listOf(
                        Keyword.asTemplateToken("Then"),
                        NewLine.asTemplateToken(),
                        Indent.asTemplateToken(),
                        Indent.asTemplateToken(),
                        Indent.asTemplateToken(),
                        Word.asTemplateToken("thing"),
                        Note.asTemplateToken("Note after closing bracket")
                    )
                )

            )

            parsedMethod.sentences should {
                it.shouldHaveSize(expectedSentences.size)
                it.forEachIndexed { index, sentence ->
                    sentence.tokens shouldBe expectedSentences[index].tokens
                }
            }
        }
        @Test
        fun `ignores invalid notes`() {
            val functionName = "ignoredNotesTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val method = KotlinWithNotes::class.java.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentences = listOf(
                TemplateSentence(
                    listOf(
                        Keyword.asTemplateToken("Given")
                    )
                ),
                TemplateSentence(
                    listOf(
                        Note.asTemplateToken("Note before When")
                    )
                ),
                TemplateSentence(
                    listOf(
                        Keyword.asTemplateToken("When")
                    )
                )
            )

            parsedMethod.sentences should {
                it.shouldHaveSize(expectedSentences.size)
                it.forEachIndexed { index, sentence ->
                    sentence.tokens shouldBe expectedSentences[index].tokens
                }
            }
        }
    }

    @Nested
    inner class Scenario {

        @Test
        fun `replaces scenario value in sentence when using scenario with infix function`() {
            val functionName = "testWithInfixScenario"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithScenario::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("assert"),
                    Word.asTemplateToken("that"),
                    Word.asTemplateToken("the"),
                    Word.asTemplateToken("extracted"),
                    Word.asTemplateToken("value"),
                    Word.asTemplateToken("is"),
                    Word.asTemplateToken("equal"),
                    Word.asTemplateToken("to"),
                    FieldValue.asTemplateToken("myScenario:value")
                )
            )

            with(parsedMethod) {
                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }

        @Test
        fun `replaces scenario value in sentence when using scenario field`() {
            val functionName = "testWithScenarioField"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithScenario::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("action"),
                    Word.asTemplateToken("with"),
                    FieldValue.asTemplateToken("myScenario:value")
                )
            )

            with(parsedMethod) {
                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }

        @Test
        fun `replaces scenario value in sentence when using scenario function`() {
            val functionName = "testWithScenarioFunction"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithScenario::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("action"),
                    Word.asTemplateToken("with"),
                    MethodValue.asTemplateToken("myScenarioFun:value")
                )
            )

            with(parsedMethod) {
                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }

        @Test
        fun `replaces scenario value in sentence when using scenario holder`() {
            val functionName = "testWithScenarioHolder"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithScenario::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("action"),
                    Word.asTemplateToken("with"),
                    FieldValue.asTemplateToken("myScenario:value"),
                )
            )

            with(parsedMethod) {
                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }
    }

    @Nested
    inner class Fixtures {

        @Test
        fun `captures the argument expression of a registered fixture factory call as a factory token`() {
            dev.kensa.fixture.FixtureRegistry.clearFixtures()
            dev.kensa.fixture.FixtureRegistry.registerFixtures(ParserFactoryFixtures)
            try {
                val functionName = "testWithFixtureFactory"
                val parser = createParserFor(aFunctionNamed(functionName))

                val method = KotlinWithFixtures::class.java.findMethod(functionName, String::class.java)
                val parsedMethod = parser.parse(method)

                val expectedSentence = TemplateSentence(
                    listOf(
                        Word.asTemplateToken("action"),
                        Word.asTemplateToken("with"),
                        FixtureFactoryValue.asTemplateToken("MyFixture::p1")
                    )
                )

                with(parsedMethod) {
                    sentences.first().tokens shouldBe expectedSentence.tokens
                }
            } finally {
                dev.kensa.fixture.FixtureRegistry.clearFixtures()
            }
        }

        @Test
        fun `parses a rendered-value parameter used as a fixture factory argument inside a fixtures subscript`() {
            dev.kensa.fixture.FixtureRegistry.clearFixtures()
            dev.kensa.fixture.FixtureRegistry.registerFixtures(ParserFactoryFixtures)
            try {
                val functionName = "handlesOrderAcknowledgedNotification"
                val parser = createParserFor(aFunctionNamed(functionName))

                val method = KotlinWithFixtureSubscript::class.java.findMethod(functionName, String::class.java)
                val parsedMethod = parser.parse(method)

                with(parsedMethod) {
                    parseErrors shouldHaveSize 0
                }
            } finally {
                dev.kensa.fixture.FixtureRegistry.clearFixtures()
            }
        }

        @Test
        fun `absorbs the fixtures accessor when a factory call is used inside a fixtures subscript`() {
            dev.kensa.fixture.FixtureRegistry.clearFixtures()
            dev.kensa.fixture.FixtureRegistry.registerFixtures(ParserFactoryFixtures)
            try {
                val functionName = "rendersFactoryInSubscript"
                val parser = createParserFor(aFunctionNamed(functionName))
                val method = KotlinWithFixtureSubscript::class.java.findMethod(functionName, String::class.java)
                val parsedMethod = parser.parse(method)

                val expectedSentence = TemplateSentence(
                    listOf(
                        Keyword.asTemplateToken("Given"),
                        Word.asTemplateToken("a"),
                        Word.asTemplateToken("product"),
                        Word.asTemplateToken("of"),
                        FixtureFactoryValue.asTemplateToken("MyFixture::provideType")
                    )
                )

                parsedMethod.sentences.first().tokens shouldBe expectedSentence.tokens
            } finally {
                dev.kensa.fixture.FixtureRegistry.clearFixtures()
            }
        }

        @Test
        fun `parses a rendered-value field used as the key of an outputs subscript`() {
            val functionName = "handlesOutputsNotification"
            val parser = createParserFor(aFunctionNamed(functionName))

            val method = KotlinWithFixtureSubscript::class.java.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                parseErrors shouldHaveSize 0
            }
        }

        @Test
        fun `replaces fixture value in sentence when using fixtures inside lambda function`() {
            val functionName = "testWithFixturesInLambda"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithFixtures::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentence = TemplateSentence(
                listOf(
                    Keyword.asTemplateToken("When"),
                    Word.asTemplateToken("something"),
                    Word.asTemplateToken("with"),
                    NewLine.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Word.asTemplateToken("a"),
                    Word.asTemplateToken("data"),
                    Word.asTemplateToken("item"),
                    Operator.asTemplateToken("="),
                    FixturesValue.asTemplateToken("MyFixture:")
                )
            )

            with(parsedMethod) {
                sentences.size shouldBe 1
                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }

        @Test
        fun `replaces fixture value in sentence when using fixtures with infix function`() {
            val functionName = "testWithInfixFixtures"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithFixtures::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("assert"),
                    Word.asTemplateToken("that"),
                    Word.asTemplateToken("the"),
                    Word.asTemplateToken("extracted"),
                    Word.asTemplateToken("value"),
                    Word.asTemplateToken("is"),
                    Word.asTemplateToken("equal"),
                    Word.asTemplateToken("to"),
                    FixturesValue.asTemplateToken("MyFixture:")
                )
            )

            with(parsedMethod) {
                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }

        @Test
        fun `replaces scenario value in sentence when using fixture`() {
            val functionName = "testWithFixtures"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithFixtures::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("action"),
                    Word.asTemplateToken("with"),
                    FixturesValue.asTemplateToken("MyFixture:")
                )
            )

            with(parsedMethod) {
                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }

        @Test
        fun `replaces scenario value in sentence when using chained fixture`() {
            val functionName = "testWithChainedFixture"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithFixtures::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("assert"),
                    Word.asTemplateToken("that"),
                    Word.asTemplateToken("the"),
                    Word.asTemplateToken("extracted"),
                    Word.asTemplateToken("character"),
                    Word.asTemplateToken("is"),
                    Word.asTemplateToken("equal"),
                    Word.asTemplateToken("to"),
                    FixturesValue.asTemplateToken("MyFixture:toString().last()")
                )
            )

            with(parsedMethod) {
                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }

        @Test
        fun `replaces scenario value in sentence when using null-safe chained fixture`() {
            val functionName = "testWithNullSafeChainedFixture"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithFixtures::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("assert"),
                    Word.asTemplateToken("that"),
                    Word.asTemplateToken("the"),
                    Word.asTemplateToken("extracted"),
                    Word.asTemplateToken("character"),
                    Word.asTemplateToken("is"),
                    Word.asTemplateToken("equal"),
                    Word.asTemplateToken("to"),
                    FixturesValue.asTemplateToken("MyFixture:toString()?.last()")
                )
            )

            with(parsedMethod) {
                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }
    }

    @Nested
    inner class Keywords {
        @Test
        internal fun `replaces 'whenever' with 'when' keyword`() {
            val functionName = "simpleTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithWhenever::class.java
            val method = javaClass.findMethod("simpleTest")
            val parsedMethod = parser.parse(method)

            val expectedSentence = TemplateSentence(
                listOf(
                    Keyword.asTemplateToken("When"),
                    Word.asTemplateToken("some"),
                    Word.asTemplateToken("action"),
                    Word.asTemplateToken("is"),
                    Word.asTemplateToken("performed")
                )
            )

            with(parsedMethod) {
                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }
    }

    @Nested
    inner class Annotations {

        @Test
        fun `recognises RenderedValueWithHint for fields on test class`() {
            val functionName = "simpleTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithHintedFields::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                with(properties) {
                    size shouldBe 2

                    assertSoftly(get("aStringField")) {
                        shouldBeInstanceOf<HintedPropertyElementDescriptor>()
                        asClue {
                            it.name shouldBe "aStringField"
                            it.isHighlight.shouldBeFalse()
                            it.isRenderedValue.shouldBeTrue()
                            it.isParameterizedTestDescription.shouldBeFalse()
                        }
                    }
                    assertSoftly(get("anIntegerField")) {
                        shouldBeInstanceOf<HintedPropertyElementDescriptor>()
                        asClue {
                            it.name shouldBe "anIntegerField"
                            it.isHighlight.shouldBeFalse()
                            it.isRenderedValue.shouldBeTrue()
                            it.isParameterizedTestDescription.shouldBeFalse()
                        }
                    }
                }
            }

            val expectedSentences = listOf(
                TemplateSentence(
                    listOf(
                        FieldValue.asTemplateToken("aStringField:"),
                        Word.asTemplateToken("of"),
                        StringLiteral.asTemplateToken("expected"),
                    )
                ),
                TemplateSentence(
                    listOf(
                        FieldValue.asTemplateToken("anIntegerField:"),
                        Word.asTemplateToken("of"),
                        NumberLiteral.asTemplateToken("10"),
                    )
                )
            )

            parsedMethod.sentences.forEachIndexed { index, sentence ->
                sentence.tokens shouldBe expectedSentences[index].tokens
            }
        }

        @Test
        fun `RenderedValueWithHint on a supertype applies to subtype properties and is overridden by a more specific directive`() {
            val functionName = "simpleTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val target = KotlinWithHierarchicalHints()
            val javaClass = KotlinWithHierarchicalHints::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod.properties) {
                size shouldBe 2

                assertSoftly(get("aJsonPath")) {
                    shouldBeInstanceOf<HintedPropertyElementDescriptor>()
                    asClue {
                        it.name shouldBe "aJsonPath"
                        val resolved = it.resolveValue(target, null) as HintedValue
                        resolved.value shouldBe "aJsonPath"
                        resolved.hint shouldBe "\$.a.b"
                    }
                }
                assertSoftly(get("anXPath")) {
                    shouldBeInstanceOf<HintedPropertyElementDescriptor>()
                    asClue {
                        it.name shouldBe "anXPath"
                        val resolved = it.resolveValue(target, null) as HintedValue
                        resolved.value shouldBe "anXPath"
                        resolved.hint shouldBe "ns:example"
                    }
                }
            }
        }

        @Test
        internal fun `recognises RenderedValue and Highlight on various Kotlin properties and functions`() {
            val functionName = "simpleTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val javaClass = KotlinWithAnnotations::class.java
            val method = javaClass.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                with(properties) {
                    size shouldBe 5

                    assertSoftly(get("field1")) {
                        shouldNotBeNull()
                        asClue {
                            it.name shouldBe "field1"
                            it.isHighlight.shouldBeTrue()
                            it.isRenderedValue.shouldBeTrue()
                            it.isParameterizedTestDescription.shouldBeFalse()
                        }
                    }
                    assertSoftly(get("property1")) {
                        shouldNotBeNull()
                        asClue {
                            it.name shouldBe "property1"
                            it.isHighlight.shouldBeTrue()
                            it.isRenderedValue.shouldBeTrue()
                            it.isParameterizedTestDescription.shouldBeFalse()
                        }
                    }
                    assertSoftly(get("propertyWithGetter")) {
                        shouldNotBeNull()
                        asClue {
                            it.name shouldBe "propertyWithGetter"
                            it.isHighlight.shouldBeTrue()
                            it.isRenderedValue.shouldBeTrue()
                            it.isParameterizedTestDescription.shouldBeFalse()
                        }
                    }
                    assertSoftly(get("throwingGetter")) {
                        shouldNotBeNull()
                        asClue {
                            it.name shouldBe "throwingGetter"
                            it.isHighlight.shouldBeFalse()
                            it.isRenderedValue.shouldBeTrue()
                            it.isParameterizedTestDescription.shouldBeFalse()
                        }
                    }
                    assertSoftly(get("lazyProperty")) {
                        shouldNotBeNull()
                        asClue {
                            it.name shouldBe "lazyProperty"
                            it.isHighlight.shouldBeTrue()
                            it.isRenderedValue.shouldBeFalse()
                            it.isParameterizedTestDescription.shouldBeFalse()

                        }
                    }
                }
                with(methods) {
                    methods.size shouldBe 6
                    assertSoftly(get("method1")) {
                        shouldNotBeNull()
                        asClue {
                            it.name shouldBe "method1"
                            it.isHighlight.shouldBeFalse()
                            it.isRenderedValue.shouldBeTrue()
                            it.isParameterizedTestDescription.shouldBeFalse()
                        }
                    }
                    assertSoftly(get("expandable1")) {
                        shouldNotBeNull()
                        asClue {
                            it.name shouldBe "expandable1"
                            it.isHighlight.shouldBeFalse()
                            it.isRenderedValue.shouldBeFalse()
                            it.isParameterizedTestDescription.shouldBeFalse()
                        }
                    }
                    assertSoftly(get("internalExpandable\$dev_kensa_core_example")) {
                        shouldNotBeNull()
                        asClue {
                            it.name shouldBe "internalExpandable\$dev_kensa_core_example"
                            it.isHighlight.shouldBeFalse()
                            it.isRenderedValue.shouldBeFalse()
                            it.isParameterizedTestDescription.shouldBeFalse()
                        }
                    }
                }
            }
        }
    }

    @Nested
    inner class Functions {

        @Test
        internal fun `parses expression function`() {
            val functionName = "simpleTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val expectedSentence = TemplateSentence(
                listOf(
                    Keyword.asTemplateToken("Given"),
                    Word.asTemplateToken("some"),
                    Word.asTemplateToken("action"),
                    Word.asTemplateToken("name"),
                    Word.asTemplateToken("is"),
                    Word.asTemplateToken("added"),
                    Word.asTemplateToken("to"),
                    Word.asTemplateToken("givens"),
                )
            )

            val method = KotlinWithExpressionFunction::class.java.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                name.shouldBe(functionName)
                parameters.descriptors.shouldBeEmpty()

                sentences.first().tokens.shouldBe(expectedSentence.tokens)
            }
        }

        @Test
        internal fun `parses extension function`() {
            val functionName = "simpleTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("assert"),
                    Word.asTemplateToken("that"),
                    RenderedValueToken("extensionFunction"),
                    Word.asTemplateToken("is"),
                    Word.asTemplateToken("equal"),
                    Word.asTemplateToken("to"),
                    StringLiteral.asTemplateToken("true")
                )
            )

            val method = KotlinWithExtensionFunction::class.java.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                name.shouldBe(functionName)
                parameters.descriptors.shouldBeEmpty()

                assertSoftly(methods["extensionFunction"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<MethodElementDescriptor>()
                }
                sentences.first().tokens.shouldBe(expectedSentence.tokens)
            }
        }

        @Test
        internal fun `parses function on class that has test interface`() {
            val functionName = "simpleTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("assert"),
                    Word.asTemplateToken("that"),
                    StringLiteral.asTemplateToken("xyz"),
                    Word.asTemplateToken("contains"),
                    StringLiteral.asTemplateToken("x")
                )
            )

            val method = KotlinWithInterface::class.java.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                name.shouldBe(functionName)
                parameters.descriptors.shouldBeEmpty()

                with(properties) {
                    assertSoftly(get("field1")) {
                        shouldBeNull()
                    }
                    assertSoftly(get("field2")) {
                        shouldNotBeNull()
                        shouldBeInstanceOf<PropertyElementDescriptor>()
                    }
                    assertSoftly(get("field3")) {
                        shouldNotBeNull()
                        shouldBeInstanceOf<PropertyElementDescriptor>()
                    }
                }

                sentences.first().tokens.shouldBe(expectedSentence.tokens)
            }
        }

        @Test
        internal fun `parses internal function`() {
            val functionName = "simpleTest\$dev_kensa_core_example"
            val parser = createParserFor(aFunctionNamed(functionName))

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("assert"),
                    Word.asTemplateToken("that"),
                    StringLiteral.asTemplateToken("true"),
                    Word.asTemplateToken("is"),
                    Word.asTemplateToken("equal"),
                    Word.asTemplateToken("to"),
                    StringLiteral.asTemplateToken("true")
                )
            )

            val method = KotlinWithInternalFunction::class.java.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                name.shouldBe("simpleTest")
                parameters.descriptors.shouldBeEmpty()
                sentences.first().tokens.shouldBe(expectedSentence.tokens)
            }
        }

        @Test
        internal fun `finds expandable sentence methods from Sources-annotated class`() {
            val functionName = "testWithExpandableSentenceFromSource"
            val parser = createParserFor(aFunctionNamed(functionName))

            val method = KotlinWithExpandableSentenceFromSources::class.java.findMethod(functionName)
            val parsedMethod = parser.parse(method)

            parsedMethod.expandableMethods
                .shouldHaveSize(1)
                .keys.first().shouldBe("expandableFromSource")
        }
    }

    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    @Nested
    inner class Parameters {
        @Test
        internal fun parsesFunctionWithParameters() {
            val functionName = "parameterizedTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("assert"),
                    Word.asTemplateToken("that"),
                    Word.asTemplateToken("first"),
                    Word.asTemplateToken("is"),
                    Word.asTemplateToken("in"),
                    StringLiteral.asTemplateToken("a"),
                    StringLiteral.asTemplateToken("b")
                )
            )

            val method = KotlinWithParameters::class.java.findMethod(functionName, java.lang.String::class.java, Integer::class.java)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                name.shouldBe("parameterizedTest")

                assertSoftly(parameters.descriptors["first"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
                assertSoftly(parameters.descriptors["second"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
                sentences.first().tokens.shouldBe(expectedSentence.tokens)
            }
        }

        @Test
        internal fun parsesFunctionWithVarargParameter() {
            val functionName = "varargTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val method = KotlinWithParameters::class.java.findMethod(functionName, Array<String>::class.java)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                name.shouldBe("varargTest")
                assertSoftly(parameters.descriptors["first"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
            }
        }

        @Test
        internal fun `parses backticked function with annotated parameters including generic array`() {
            val functionName = "perform line diagnostics check when there is no active session"
            val parser = createParserFor(aFunctionNamed("`$functionName`"))

            val method = KotlinWithParameters::class.java.findMethod(
                functionName,
                KotlinWithParameters.Actor.Scenario::class.java,
                java.lang.String::class.java,
                emptyArray<Pair<String, String>>().javaClass,
                java.lang.String::class.java
            )
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                name.shouldBe(functionName)
                assertSoftly(parameters.descriptors["dailyMaxCurrentRates"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
                assertSoftly(parameters.descriptors["sessionCheckScenario"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
            }
        }

        @Test
        internal fun parsesVariousExpandableSentenceStyles() {
            // Need to hook into the parser via a standard test function...
            val functionName = "parameterizedTest"
            val parser = createParserFor(aFunctionNamed(functionName))

            val testMethod = KotlinWithParameters::class.java.findMethod(functionName, java.lang.String::class.java, Integer::class.java)
            val parsedTestMethod = parser.parse(testMethod)

            parsedTestMethod.expandableMethods
                .shouldHaveSize(5)
                .should {
                    verifyExtensionFunction(it, "anExtensionFunction")
                    verifyFunctionWithContextParameter(it, "aFunctionWithContextParametersBeforeFn")
                    verifyFunctionWithContextParameter(it, "aFunctionWithContextParametersBeforeContext")
                    verifyExtensionFunctionWithContextParameters(it, "anExtensionFunctionWithContextParameters")
                    verifyFunctionWithNullableFloat(it, "aFunctionWithNullableFloat")
                }

        }

        private fun verifyExtensionFunction(map: Map<String, ParsedExpandableMethod>, functionName: String) {
            map[functionName].shouldNotBeNull {
                assertSoftly(parameters.descriptors["receiver"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
                assertSoftly(parameters.descriptors["first"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
                assertSoftly(parameters.descriptors["second"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
            }
        }

        private fun verifyFunctionWithContextParameter(map: Map<String, ParsedExpandableMethod>, functionName: String) {
            map[functionName].shouldNotBeNull {
                assertSoftly(parameters.descriptors["context$1"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
                assertSoftly(parameters.descriptors["first"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
                assertSoftly(parameters.descriptors["second"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
            }
        }

        private fun verifyFunctionWithNullableFloat(map: Map<String, ParsedExpandableMethod>, functionName: String) {
            map[functionName].shouldNotBeNull {
                assertSoftly(parameters.descriptors["first"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
            }
        }

        private fun verifyExtensionFunctionWithContextParameters(map: Map<String, ParsedExpandableMethod>, functionName: String) {
            map[functionName].shouldNotBeNull {
                assertSoftly(parameters.descriptors["context$1"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
                assertSoftly(parameters.descriptors["receiver"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
                assertSoftly(parameters.descriptors["first"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
                assertSoftly(parameters.descriptors["second"]) {
                    shouldNotBeNull()
                    shouldBeInstanceOf<ParameterElementDescriptor>()
                }
            }
        }
    }

    @Nested
    inner class ReplaceSentence {

        @Test
        fun `replaces sentence with plain words`() {
            val sentences = parseMethod("replacedWithPlainWords")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("a"),
                Word.asTemplateToken("simple"),
                Word.asTemplateToken("replacement"),
            )).tokens
        }

        @Test
        fun `replaces sentence with field interpolation`() {
            val sentences = parseMethod("replacedWithFieldInterpolation")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("tracking"),
                Word.asTemplateToken("id"),
                Word.asTemplateToken("is"),
                FieldValue.asTemplateToken("trackingId:"),
            )).tokens
        }

        @Test
        fun `replaces sentence with fixtures interpolation`() {
            val sentences = parseMethod("replacedWithFixturesInterpolation")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("order"),
                FixturesValue.asTemplateToken("trackingId:"),
                Word.asTemplateToken("is"),
                Word.asTemplateToken("pending"),
            )).tokens
        }

        @Test
        fun `replaces sentence with chained fixtures interpolation`() {
            val sentences = parseMethod("replacedWithChainedFixturesInterpolation")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("order"),
                FixturesValue.asTemplateToken("trackingId:value"),
                Word.asTemplateToken("is"),
                Word.asTemplateToken("pending"),
            )).tokens
        }

        @Test
        fun `replaces sentence with null-safe chained fixtures interpolation`() {
            val sentences = parseMethod("replacedWithNullSafeChainedFixturesInterpolation")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("order"),
                FixturesValue.asTemplateToken("trackingId:value"),
                Word.asTemplateToken("is"),
                Word.asTemplateToken("pending"),
            )).tokens
        }

        @Test
        fun `replaces sentence with outputs-by-key interpolation`() {
            val sentences = parseMethod("replacedWithOutputsByKeyInterpolation")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("result"),
                OutputsValueByKey.asTemplateToken("trackingKey:value"),
                Word.asTemplateToken("is"),
                Word.asTemplateToken("received"),
            )).tokens
        }

        @Test
        fun `replaces sentence with null-safe outputs-by-key interpolation`() {
            val sentences = parseMethod("replacedWithNullSafeOutputsByKeyInterpolation")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("result"),
                OutputsValueByKey.asTemplateToken("trackingKey:value"),
                Word.asTemplateToken("is"),
                Word.asTemplateToken("received"),
            )).tokens
        }

        @Test
        fun `replaces sentence with outputs-by-name interpolation`() {
            val sentences = parseMethod("replacedWithOutputsByNameInterpolation")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("result"),
                OutputsValueByName.asTemplateToken("trackingName:value"),
                Word.asTemplateToken("is"),
                Word.asTemplateToken("received"),
            )).tokens
        }

        @Test
        fun `replaces sentence with null-safe outputs-by-name interpolation`() {
            val sentences = parseMethod("replacedWithNullSafeOutputsByNameInterpolation")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("result"),
                OutputsValueByName.asTemplateToken("trackingName:value"),
                Word.asTemplateToken("is"),
                Word.asTemplateToken("received"),
            )).tokens
        }

        @Test
        fun `replaces sentence with multiple interpolations`() {
            val sentences = parseMethod("replacedWithMultipleInterpolations")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                FieldValue.asTemplateToken("trackingId:"),
                Word.asTemplateToken("and"),
                FixturesValue.asTemplateToken("orderId:"),
                Word.asTemplateToken("are"),
                Word.asTemplateToken("both"),
                Word.asTemplateToken("valid"),
            )).tokens
        }

        @Test
        fun `replaces multiple statements independently`() {
            val sentences = parseMethod("replacedMultipleStatements")
            sentences.shouldHaveSize(2)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("network"),
                Word.asTemplateToken("will"),
                Word.asTemplateToken("complete"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("order"),
            )).tokens
            sentences[1].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Then"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("result"),
                Word.asTemplateToken("is"),
                Word.asTemplateToken("confirmed"),
            )).tokens
        }

        @Test
        fun `does not affect subsequent statements`() {
            val sentences = parseMethod("replacedAndSubsequentStatementsUnaffected")
            sentences.shouldHaveSize(2)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("open"),
                Word.asTemplateToken("network"),
                Word.asTemplateToken("will"),
                Word.asTemplateToken("complete"),
                Word.asTemplateToken("the"),
                Word.asTemplateToken("order"),
                FixturesValue.asTemplateToken("trackingId:"),
            )).tokens
            sentences[1].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("When"),
                Word.asTemplateToken("do"),
                Word.asTemplateToken("something"),
            )).tokens
        }

        private fun parseMethod(methodName: String): List<TemplateSentence> {
            val parser = createParserFor(aFunctionNamed(methodName))
            val method = KotlinWithReplaceSentence::class.java.findMethod(methodName)
            return parser.parse(method).sentences
        }
    }

    @Nested
    inner class ExpressionExpandable {

        @Test
        fun `renders expression-bodied expandable sentence`() {
            val parser = createParserFor(aFunctionNamed("simpleTest"))
            val method = KotlinExpressionExpandable::class.java.findMethod("simpleTest")
            val parsedMethod = parser.parse(method)

            val sentences = parsedMethod.expandableMethods["theCorrectDetails"].shouldNotBeNull().sentences
            sentences.shouldHaveSize(1)
            sentences[0].tokens.map { it.template }.shouldContainAll("aFirstName:", "aLastName:", "John", "Smith")
        }

        @Test
        fun `strips wrapping arrayOf call from expression-bodied expandable`() {
            val parser = createParserFor(aFunctionNamed("simpleTest"))
            val method = KotlinExpressionExpandable::class.java.findMethod("simpleTest")
            val parsedMethod = parser.parse(method)

            val tokens = parsedMethod.expandableMethods["theCorrectDetails"].shouldNotBeNull().sentences[0].tokens
            tokens.shouldBe(
                listOf(
                    FieldValue.asTemplateToken("aFirstName:"),
                    Word.asTemplateToken("of"),
                    StringLiteral.asTemplateToken("John"),
                    FieldValue.asTemplateToken("aLastName:"),
                    Word.asTemplateToken("of"),
                    StringLiteral.asTemplateToken("Smith"),
                )
            )
        }

        @Test
        fun `strips wrapping call with non-stdlib name`() {
            val parser = createParserFor(aFunctionNamed("simpleTest"))
            val method = KotlinExpressionExpandable::class.java.findMethod("simpleTest")
            val parsedMethod = parser.parse(method)

            val tokens = parsedMethod.expandableMethods["theCorrectDetailsViaMatchers"].shouldNotBeNull().sentences[0].tokens
            tokens.shouldBe(
                listOf(
                    FieldValue.asTemplateToken("aFirstName:"),
                    FieldValue.asTemplateToken("aLastName:"),
                )
            )
        }

        @Test
        fun `leaves binary expression body unchanged`() {
            val parser = createParserFor(aFunctionNamed("simpleTest"))
            val method = KotlinExpressionExpandable::class.java.findMethod("simpleTest")
            val parsedMethod = parser.parse(method)

            val tokens = parsedMethod.expandableMethods["aCombinationOfCalls"].shouldNotBeNull().sentences[0].tokens
            tokens.map { it.template }.shouldContainAll("an", "a", "b")
        }

        @Test
        fun `chained call after argument-less expandable stays in the sentence`() {
            val parser = createParserFor(aFunctionNamed("chainedAfterArgumentlessExpandable"))
            val method = KotlinExpressionExpandable::class.java.findMethod("chainedAfterArgumentlessExpandable")
            val tokens = parser.parse(method).sentences.single().tokens

            val expandable = tokens.filterIsInstance<ExpandableTemplateToken>().single()
            expandable.parameterTokens.shouldBeEmpty()
            tokens.dropWhile { it !is ExpandableTemplateToken }.drop(1).map { it.template } shouldBe
                listOf("and", "aFirstName:", "of", "John", "and", "aLastName:", "of", "Smith")
        }

        @Test
        fun `chained call after expandable with arguments stays in the sentence`() {
            val parser = createParserFor(aFunctionNamed("chainedAfterExpandableWithArguments"))
            val method = KotlinExpressionExpandable::class.java.findMethod("chainedAfterExpandableWithArguments")
            val tokens = parser.parse(method).sentences.single().tokens

            tokens.filterIsInstance<ExpandableTemplateToken>().single().parameterTokens.map { it.template } shouldBe listOf("Mr")
            tokens.dropWhile { it !is ExpandableTemplateToken }.drop(1).map { it.template } shouldBe
                listOf("and", "aFirstName:", "of", "John")
        }

        @Test
        fun `chained call after argument-less expandable value stays in the sentence`() {
            val parser = createParserFor(aFunctionNamed("chainedAfterArgumentlessExpandableValue"))
            val method = KotlinExpressionExpandable::class.java.findMethod("chainedAfterArgumentlessExpandableValue")
            val tokens = parser.parse(method).sentences.single().tokens

            tokens.filterIsInstance<ExpandableValueTemplateToken>().single().parameterTokens.shouldBeEmpty()
            tokens.dropWhile { it !is ExpandableValueTemplateToken }.drop(1).map { it.template } shouldBe
                listOf("and", "aFirstName:", "of", "John")
        }

        @Test
        fun `a property annotated ExpandableRenderedValue is an expandable value`() {
            val parser = createParserFor(aFunctionNamed("expandableValueProperty"))
            val method = KotlinExpressionExpandable::class.java.findMethod("expandableValueProperty")
            val tokens = parser.parse(method).sentences.single().tokens

            tokens.filterIsInstance<ExpandableValueTemplateToken>().single().name shouldBe "theObservedFields"
        }

        @Test
        fun `chained call after argument-less navigated expandable stays in the sentence`() {
            val parser = createParserFor(aFunctionNamed("chainedAfterArgumentlessNavigatedExpandable"))
            val method = KotlinExpressionExpandable::class.java.findMethod("chainedAfterArgumentlessNavigatedExpandable")
            val tokens = parser.parse(method).sentences.single().tokens

            tokens.filterIsInstance<ExpandableTemplateToken>().single().parameterTokens.shouldBeEmpty()
            tokens.dropWhile { it !is ExpandableTemplateToken }.drop(1).map { it.template } shouldBe
                listOf("and", "aFirstName:", "of", "John")
        }

        @Test
        fun `navigated expandable with arguments keeps its arguments`() {
            val parser = createParserFor(aFunctionNamed("chainedAfterNavigatedExpandableWithArguments"))
            val method = KotlinExpressionExpandable::class.java.findMethod("chainedAfterNavigatedExpandableWithArguments")
            val tokens = parser.parse(method).sentences.single().tokens

            tokens.filterIsInstance<ExpandableTemplateToken>().single().parameterTokens.map { it.template } shouldBe listOf("Mr")
            tokens.dropWhile { it !is ExpandableTemplateToken }.drop(1).map { it.template } shouldBe
                listOf("and", "aFirstName:", "of", "John")
        }

        @Test
        fun `renders expression-bodied test method`() {
            val parser = createParserFor(aFunctionNamed("expressionBodiedTest"))
            val method = KotlinExpressionExpandable::class.java.findMethod("expressionBodiedTest")
            val parsedMethod = parser.parse(method)

            parsedMethod.sentences.shouldHaveSize(1)
            parsedMethod.sentences[0].tokens.shouldNotBeEmpty()
        }
    }

    @Nested
    inner class Ignore {

        @Test
        fun `ignores a single statement`() {
            val sentences = parseMethod("ignoresSingleStatement")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
            )).tokens
        }

        @Test
        fun `ignores arrayOf line in block-body expandable`() {
            val parser = createParserFor(aFunctionNamed("ignoresSingleStatement"))
            val method = KotlinWithIgnoreHint::class.java.findMethod("ignoresSingleStatement")
            val tokens = parser.parse(method).expandableMethods["blockBodyExpandable"].shouldNotBeNull().sentences[0].tokens
            tokens.map { it.template }.shouldNotContain("ignored")
            tokens.map { it.template }.shouldContainAll("aFirstName:", "aLastName:", "John", "Smith")
        }

        @Test
        fun `ignores two statements`() {
            val sentences = parseMethod("ignoresTwoStatements")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
            )).tokens
        }

        @Test
        fun `renders value below ignored line`() {
            val sentences = parseMethod("rendersValueBelowIgnoredLine")
            sentences.shouldHaveSize(1)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Word.asTemplateToken("the"),
                Word.asTemplateToken("tracking"),
                Word.asTemplateToken("id"),
                Word.asTemplateToken("is"),
                FieldValue.asTemplateToken("trackingId:"),
            )).tokens
        }

        private fun parseMethod(methodName: String): List<TemplateSentence> {
            val parser = createParserFor(aFunctionNamed(methodName))
            val method = KotlinWithIgnoreHint::class.java.findMethod(methodName)
            return parser.parse(method).sentences
        }
    }

    @Nested
    inner class MomentMarking {

        @Test
        fun `marking a Moment property is dropped from the sentence`() {
            parseTemplates("markedAction") shouldBe listOf("When", "some", "action")
        }

        @Test
        fun `marking anything other than a Moment stays in the sentence`() {
            parseTemplates("markingWithoutAMoment") shouldBe listOf("When", "a", "brush", "marking", "the", "colour")
        }

        private fun parseTemplates(functionName: String) =
            createParserFor(aFunctionNamed(functionName)).parse(KotlinWithMoment::class.java.findMethod(functionName)).sentences.single().tokens.map { it.template }
    }

    @Nested
    inner class VarargSugar {

        @Test
        fun `having reads as a word, its arguments stay substituted and the spread is dropped`() {
            parseTemplates("havingTest").single() shouldBe listOf("assert", "that", "the", "response", "having", "aStatus:", "aBody:", "is", "equal", "to", "ok")
        }

        @Test
        fun `every vararg sugar word reads as a word`() {
            parseTemplates("otherWordsTest").map { it[4] } shouldBe listOf("has", "have", "including", "containing", "with")
        }

        private fun parseTemplates(functionName: String) =
            createParserFor(aFunctionNamed(functionName)).parse(KotlinWithVarargSugar::class.java.findMethod(functionName)).sentences.map { sentence -> sentence.tokens.map { it.template } }
    }

    @Nested
    inner class InheritedSourceMembers {

        @Test
        fun `a hinted property an object source inherits from a sealed parent resolves against the object`() {
            val hinted = parse<KotlinWithObjectSources>().properties.getValue("aSealedField").resolveValue(KotlinWithObjectSources()).shouldBeInstanceOf<HintedValue>()

            hinted.value shouldBe "aSealedField"
            hinted.hint shouldBe "a/field"
        }

        @Test
        fun `a hinted property an object source inherits from an abstract parent resolves against the object`() {
            val hinted = parse<KotlinWithObjectSources>().properties.getValue("anAbstractField").resolveValue(KotlinWithObjectSources()).shouldBeInstanceOf<HintedValue>()

            hinted.hint shouldBe "abstract/field"
        }

        @Test
        fun `a rendered property and method an object source inherits resolve against the object`() {
            val parsed = parse<KotlinWithObjectSources>()

            parsed.properties.getValue("aSealedValue").resolveValue(KotlinWithObjectSources()) shouldBe "a value"
            parsed.methods.getValue("aSealedMethod").resolveValue(KotlinWithObjectSources()) shouldBe "a method"
        }

        @Test
        fun `the last listed of two object sources sharing a property name wins`() {
            val hinted = parse<KotlinWithTwoObjectSources>().properties.getValue("aSealedField").resolveValue(KotlinWithTwoObjectSources()).shouldBeInstanceOf<HintedValue>()

            hinted.hint shouldBe "b/field"
        }

        @Test
        fun `a sealed source with no instance resolves to nothing without calling the accessor`() {
            val parsed = parse<KotlinWithSealedSource>()

            val stderr = capturingStdErr {
                parsed.properties.getValue("aSealedField").resolveValue(KotlinWithSealedSource()).shouldBeNull()
                parsed.properties.getValue("aSealedValue").resolveValue(KotlinWithSealedSource()).shouldBeNull()
                parsed.methods.getValue("aSealedMethod").resolveValue(KotlinWithSealedSource()).shouldBeNull()
            }

            stderr shouldNotContain "KotlinWithSealedSource"
        }

        private inline fun <reified T : Any> parse() = createParserFor(aFunctionNamed("simpleTest")).parse(T::class.java.findMethod("simpleTest"))

        private fun capturingStdErr(block: () -> Unit): String {
            val original = System.err
            val captured = java.io.ByteArrayOutputStream()
            System.setErr(java.io.PrintStream(captured))
            try {
                block()
            } finally {
                System.setErr(original)
            }
            return captured.toString()
        }
    }

    private fun aFunctionNamed(functionName: String): (KotlinParser.FunctionDeclarationContext) -> Boolean = { it.simpleIdentifier().text == functionName.substringBefore("$") }

    @Nested
    inner class LocalDeclarations {

        private fun parse(name: String) =
            createParserFor(aFunctionNamed(name)).parse(KotlinWithLocalDeclarations::class.java.findMethod(name))

        private fun ParsedMethod.templates(): List<List<String>> =
            sentences.map { sentence -> sentence.tokens.map { it.template }.filter { it.isNotBlank() } }

        private val whenStep = listOf("When", "some", "action", "is", "performed")

        @Test
        fun `local lambda is skipped without an error`() {
            val parsed = parse("localLambda")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(whenStep)
        }

        @Test
        fun `local lambda in the middle keeps the steps either side`() {
            val parsed = parse("localLambdaInTheMiddle")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(whenStep, whenStep)
        }

        @Test
        fun `local function is skipped without an error`() {
            val parsed = parse("localFunction")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(whenStep)
        }

        @Test
        fun `local function with a block body keeps the steps either side`() {
            val parsed = parse("localFunctionWithBlockBody")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(whenStep, whenStep)
        }
    }

    private fun createParserFor(isTest: (KotlinParser.FunctionDeclarationContext) -> Boolean): MethodParser =
        MethodParser(
            ParserCache(),
            configuration,
            CompositeParserDelegate(
                configuration.sourceCode,
                listOf(
                    KotlinParserDelegate(isTest, configuration.antlrErrorListenerDisabled, configuration.antlrPredicationMode, configuration.sourceCode)
                )
            )
        )

    private val List<TemplateToken>.printable: String
        get() = mapIndexed { tokenIndex, token -> "$tokenIndex. ${token.javaClass.simpleName}: ${token.types}, '${token.template}'" }
                .joinToString(separator = "\n")

    private fun List<TemplateSentence>.shouldBeTheSameAs(expectedSentences: List<TemplateSentence>) {
        val indent = "|    "
        this.forEachIndexed { sentenceIndex, sentence ->
            withClue(
                """
                |Sentence index: $sentenceIndex
                |Expected:
                ${expectedSentences[sentenceIndex].tokens.printable.prependIndent(indent)}
                |Actual:
                ${sentence.tokens.printable.prependIndent(indent)}
                """.trimMargin()
            ) {
                expectedSentences[sentenceIndex].tokens.forEachIndexed { tokenIndex, expectedToken ->
                    withClue("Token $tokenIndex") {
                        sentence.tokens[tokenIndex] shouldBe expectedToken
                    }
                }
                sentence.tokens shouldContainExactly expectedSentences[sentenceIndex].tokens
            }
        }

        this shouldHaveSize expectedSentences.size
    }

    companion object {
        @JvmStatic
        fun rawStrings() = listOf(
            arguments("oneLine", listOf(StringLiteral.asTemplateToken("Hello, World!"))),
            arguments("quotes", listOf(StringLiteral.asTemplateToken("{\"greeting\": \"Hello, \"World\"\"}"))),
            arguments("quotesNextToDelimiters", listOf(StringLiteral.asTemplateToken("\"quoted\""))),
            arguments("delimitersOnTheirOwnLines", listOf(TextBlock.asTemplateToken("            {\n              \"greeting\": \"Hello\"\n            }"))),
            arguments("textNextToDelimiters", listOf(TextBlock.asTemplateToken("first\nsecond"))),
            arguments("reference", listOf(StringLiteral.asTemplateToken("say \""), Word.asTemplateToken("name"), StringLiteral.asTemplateToken("\" twice"))),
            arguments("referenceBeforeClosingQuote", listOf(StringLiteral.asTemplateToken("say \""), Word.asTemplateToken("name"), StringLiteral.asTemplateToken("\""))),
            arguments("referenceOnItsOwnLine", listOf(StringLiteral.asTemplateToken("one "), Word.asTemplateToken("name"), StringLiteral.asTemplateToken(" two"))),
            arguments("empty", emptyList<TemplateToken>()),
        )

        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            ExpandableInvocationContextHolder.bindToCurrentThread(ExpandableInvocationContext())
        }

        @AfterAll
        @JvmStatic
        fun afterAll() {
            ExpandableInvocationContextHolder.clearFromThread()
        }
    }
}
object ParserFactoryFixtures : dev.kensa.fixture.FixtureContainer {
    @dev.kensa.Fixture("MyFixture")
    fun myFixture(arg: String) = dev.kensa.fixture.fixture("MyFixture") { arg }
}
