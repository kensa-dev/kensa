package dev.kensa.parse.java

import dev.kensa.Configuration
import dev.kensa.context.ExpandableInvocationContext
import dev.kensa.context.ExpandableInvocationContextHolder
import dev.kensa.example.*
import dev.kensa.parse.*
import dev.kensa.sentence.TemplateSentence
import dev.kensa.sentence.TemplateToken.ExpandableTemplateToken
import dev.kensa.sentence.TemplateToken.ExpandableValueTemplateToken
import dev.kensa.sentence.TemplateToken.SimpleTemplateToken
import dev.kensa.sentence.TemplateToken.Type.*
import dev.kensa.sentence.asTemplateToken
import dev.kensa.util.allProperties
import dev.kensa.util.findMethod
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.equality.FieldsEqualityCheckConfig
import io.kotest.matchers.equality.shouldBeEqualToComparingFields
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.*
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.io.path.Path
import kotlin.reflect.KClass
import kotlin.reflect.KProperty

internal class JavaMethodParserTest {

    private val configuration = Configuration()

    @BeforeEach
    internal fun setUp() {
        configuration.apply {
            sourceLocations = listOf(Path("src/example/java"))
        }
    }

    @Nested
    inner class Parsing {

        @Test
        fun `parse method with blocks`() {
            val methodName = "blocksTest"
            val parser = createParserFor(classMethodNamed(methodName))

            val expectedSentences = listOf(
                TemplateSentence(
                    listOf(
                        Keyword.asTemplateToken("Given"),
                    )
                ),
                TemplateSentence(
                    listOf(
                        Keyword.asTemplateToken("When"),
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
                    )
                )
            )

            val method = JavaWithBlocks::class.java.findMethod(methodName)
            val parsedMethod = parser.parse(method)

            parsedMethod.sentences.forEachIndexed { index, sentence ->
                sentence.tokens shouldBe expectedSentences[index].tokens
            }
        }

        @ParameterizedTest
        @MethodSource("dev.kensa.parse.java.JavaMethodParserTest#textBlocks")
        fun `renders the text of a text block`(methodName: String, expected: List<String>) {
            val parsedMethod = createParserFor(classMethodNamed(methodName)).parse(JavaWithTextBlocks::class.java.findMethod(methodName))

            parsedMethod.parseErrors.shouldBeEmpty()
            parsedMethod.sentences.single().tokens.filter { TextBlock in it.types }.map { it.template } shouldBe expected
        }

        @Test
        fun `renders a string with a space escape`() {
            val methodName = "spaceEscapeInAString"
            val parsedMethod = createParserFor(classMethodNamed(methodName)).parse(JavaWithTextBlocks::class.java.findMethod(methodName))

            parsedMethod.parseErrors.shouldBeEmpty()
            parsedMethod.sentences.single().tokens.last().template shouldBe "a\\sb"
        }

        @Test
        internal fun `parses test method`() {
            val methodName = "simpleTest"
            val parser = createParserFor(classMethodNamed(methodName))

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("assert"),
                    Word.asTemplateToken("that"),
                    StringLiteral.asTemplateToken("string"),
                    Word.asTemplateToken("is"),
                    Word.asTemplateToken("not"),
                    Word.asTemplateToken("blank"),
                )
            )
            val expectedExpandableSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("some"),
                    Word.asTemplateToken("builder"),
                    NewLine.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Word.asTemplateToken("with"),
                    Word.asTemplateToken("something"),
                    NewLine.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Indent.asTemplateToken(),
                    Word.asTemplateToken("build")
                )
            )

            val method = JavaWithVariousFields::class.java.findMethod(methodName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                name.shouldBe(methodName)
                parameters.descriptors.shouldBeEmpty()

                with(properties) {
                    get("field1")
                        .shouldBeNull()
                    get("field2")
                        .shouldNotBeNull()
                        .shouldBeEqualToComparingFields(ElementDescriptor.forProperty(JavaWithInterface::class.propertyNamed("field2")))
                    get("field3")
                        .shouldNotBeNull()
                        .shouldBeEqualToComparingFields(ElementDescriptor.forProperty(JavaWithInterface::class.propertyNamed("field3")), ignoringHighlightProperty())
                }
                methods[methodName]
                    .shouldBeNull()

                assertSoftly(expandableMethods["expandable1"]) {
                    shouldNotBeNull()
                    sentences.shouldHaveSize(1)
                    sentences.first().tokens.shouldBe(expectedExpandableSentence.tokens)
                }
                sentences.first().tokens.shouldBe(expectedSentence.tokens)
            }
        }
    }

    @Nested
    inner class Scenario {

        @Test
        internal fun `parses a class method using a scenario`() {
            val methodName = "usingAScenario"
            val parser = createParserFor(classMethodNamed(methodName))

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("do"),
                    Word.asTemplateToken("something"),
                    FieldValue.asTemplateToken("scenario:foo()")
                )
            )

            val method = JavaWithScenario::class.java.findMethod(methodName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                methodName.shouldBe("usingAScenario")

                with(properties) {
                    get("foo")
                        .shouldBeNull()
                    get("scenario")
                        .shouldNotBeNull()
                        .shouldBeEqualToComparingFields(ElementDescriptor.forProperty(JavaWithScenario::class.propertyNamed("scenario")))
                }

                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }
    }

    @Nested
    inner class Notes {

        @Test
        fun `recognises valid notes`() {
            val functionName = "notesTest"
            val parser = createParserFor(classMethodNamed(functionName))

            val method = JavaWithNotes::class.java.findMethod(functionName)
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
                        NewLine.asTemplateToken(),
                        Indent.asTemplateToken(),
                        Indent.asTemplateToken(),
                        Indent.asTemplateToken(),
                        Indent.asTemplateToken(),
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
            val parser = createParserFor(classMethodNamed(functionName))

            val method = JavaWithNotes::class.java.findMethod(functionName)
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
    inner class Interfaces {

        @Test
        internal fun `parses an interface method`() {
            val methodName = "methodOnInterface"
            val parser = createParserFor({ false }, interfaceMethodNamed(methodName))

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("do"),
                    Word.asTemplateToken("something"),
                )
            )

            val method = JavaWithInterface::class.java.findMethod(methodName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                methodName.shouldBe(methodName)
                parameters.descriptors.shouldBeEmpty()

                with(properties) {
                    get("field4")
                        .shouldBeNull()
                    get("field5")
                        .shouldNotBeNull()
                        .shouldBeEqualToComparingFields(ElementDescriptor.forProperty(JavaWithInterface::class.propertyNamed("field5")))
                    get("field6")
                        .shouldNotBeNull()
                        .shouldBeEqualToComparingFields(ElementDescriptor.forProperty(JavaWithInterface::class.propertyNamed("field6")), ignoringHighlightProperty())
                }

                methods[methodName]
                    .shouldBeNull()

                sentences.first().tokens shouldBe expectedSentence.tokens
            }
        }

        @Test
        internal fun `parses method on class that implements interface`() {
            val methodName = "classTestMethod"
            val parser = createParserFor(classMethodNamed(methodName))

            val expectedSentence = TemplateSentence(
                listOf(
                    Word.asTemplateToken("assert"),
                    Word.asTemplateToken("that"),
                    StringLiteral.asTemplateToken("xyz"),
                    Word.asTemplateToken("contains"),
                    StringLiteral.asTemplateToken("x")
                )
            )

            val method = JavaWithInterface::class.java.findMethod(methodName)
            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                name.shouldBe(methodName)
                parameters.descriptors.shouldBeEmpty()

                with(properties) {
                    assertSoftly(get("field1")) {
                        shouldBeNull()
                    }
                    get("field2")
                        .shouldNotBeNull()
                        .shouldBeEqualToComparingFields(ElementDescriptor.forProperty(JavaWithInterface::class.propertyNamed("field2")))
                    get("field3")
                        .shouldNotBeNull()
                        .shouldBeEqualToComparingFields(ElementDescriptor.forProperty(JavaWithInterface::class.propertyNamed("field3")), ignoringHighlightProperty())
                }

                methods[methodName]
                    .shouldBeNull()

                sentences.first().tokens.shouldBe(expectedSentence.tokens)
            }
        }
    }

    @Nested
    inner class ExpandableSentences {

        @Test
        internal fun `parses method with parameters`() {
            val methodName = "methodWithParameters"
            val parser = createParserFor(classMethodNamed(methodName))

            val expectedSentences = listOf(
                TemplateSentence(
                    listOf(
                        Word.asTemplateToken("assert"),
                        Word.asTemplateToken("that"),
                        Word.asTemplateToken("first"),
                        Word.asTemplateToken("is"),
                        Word.asTemplateToken("in"),
                        StringLiteral.asTemplateToken("a"),
                        StringLiteral.asTemplateToken("b")
                    )
                ),
                TemplateSentence(
                    listOf(
                        Word.asTemplateToken("assert"),
                        Word.asTemplateToken("that"),
                        ParameterValue.asTemplateToken("second:"),
                        Word.asTemplateToken("is"),
                        Word.asTemplateToken("equal"),
                        Word.asTemplateToken("to"),
                        Word.asTemplateToken("MY_PARAMETER_VALUE"),
                    )
                )
            )

            val method = JavaWithParameters::class.java.findMethod(methodName, String::class.java, String::class.java)
            val firstParameter = method.parameters.first()
            val secondParameter = method.parameters.last()

            val parsedMethod = parser.parse(method)

            with(parsedMethod) {
                name.shouldBe(methodName)
                parameters.descriptors["first"]
                    .shouldNotBeNull()
                    .shouldBeEqualToComparingFields(ElementDescriptor.forParameter(firstParameter, "first", 0))
                parameters.descriptors["second"]
                    .shouldNotBeNull()
                    .shouldBeEqualToComparingFields(ElementDescriptor.forParameter(secondParameter, "second", 1))

                sentences.map { it.tokens }.shouldBe(expectedSentences.map { it.tokens })
            }
        }
    }

    @Nested
    inner class ChainedExpandable {

        @Test
        fun `chained call after argument-less expandable stays in the sentence`() {
            val tokens = parseTokens("chainedAfterArgumentlessExpandable")

            tokens.filterIsInstance<ExpandableTemplateToken>().single().parameterTokens.shouldBeEmpty()
            tokens.dropWhile { it !is ExpandableTemplateToken }.drop(1).map { it.template } shouldBe listOf("and", "aFirstName:")
        }

        @Test
        fun `chained call after expandable with arguments stays in the sentence`() {
            val tokens = parseTokens("chainedAfterExpandableWithArguments")

            tokens.filterIsInstance<ExpandableTemplateToken>().single().parameterTokens.map { it.template } shouldBe listOf("Mr")
            tokens.dropWhile { it !is ExpandableTemplateToken }.drop(1).map { it.template } shouldBe listOf("and", "aFirstName:")
        }

        private fun parseTokens(methodName: String) =
            createParserFor(classMethodNamed(methodName)).parse(JavaWithChainedExpandable::class.java.findMethod(methodName)).sentences.single().tokens
    }

    @Nested
    inner class ExpandableValue {

        @Test
        fun `a field annotated ExpandableRenderedValue is an expandable value`() {
            parseTokens("expandableValueField").filterIsInstance<ExpandableValueTemplateToken>().single().name shouldBe "theObservedFields"
        }

        @Test
        fun `a method annotated ExpandableRenderedValue called through this is not an expandable value`() {
            parseTokens("qualifiedCallToExpandableValueMethod").filterIsInstance<ExpandableValueTemplateToken>().shouldBeEmpty()
        }

        private fun parseTokens(methodName: String) =
            createParserFor(classMethodNamed(methodName)).parse(JavaWithExpandableValue::class.java.findMethod(methodName)).sentences.single().tokens
    }

    @Nested
    inner class MomentMarking {

        @Test
        fun `marking a Moment field is dropped from the sentence`() {
            parseTemplates("markedAction") shouldBe listOf("When", "some", "action")
        }

        @Test
        fun `marking anything other than a Moment stays in the sentence`() {
            parseTemplates("markingWithoutAMoment") shouldBe listOf("When", "a", "brush", "marking", "the", "colour")
        }

        private fun parseTemplates(methodName: String) =
            createParserFor(classMethodNamed(methodName)).parse(JavaWithMoment::class.java.findMethod(methodName)).sentences.single().tokens.map { it.template }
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
        fun `replaces sentence and leaves subsequent statements unaffected`() {
            val sentences = parseMethod("replacedAndSubsequentStatementsUnaffected")
            sentences.shouldHaveSize(2)
            sentences[0].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("Given"),
                Word.asTemplateToken("a"),
                Word.asTemplateToken("simple"),
                Word.asTemplateToken("replacement"),
            )).tokens
            sentences[1].tokens shouldBe TemplateSentence(listOf(
                Keyword.asTemplateToken("When"),
            )).tokens
        }

        @Test
        fun `replaces a local variable declaration`() {
            val sentences = parseMethod("replacedLocalVariable")
            sentences.map { sentence -> sentence.tokens.map { it.template }.filter { it.isNotBlank() } } shouldBe listOf(
                listOf("Given", "a", "simple", "replacement"),
                listOf("When"),
            )
        }

        private fun parseMethod(methodName: String): List<TemplateSentence> {
            val parser = createParserFor(classMethodNamed(methodName))
            val method = JavaWithReplaceSentence::class.java.findMethod(methodName)
            return parser.parse(method).sentences
        }
    }

    @Nested
    inner class IgnoreHint {

        @Test
        fun `omits an ignored statement from the rendered sentences`() {
            val sentences = parseMethod("withIgnoredStatement")
            sentences.shouldHaveSize(2)
            sentences[0].tokens shouldBe TemplateSentence(listOf(Keyword.asTemplateToken("Given"))).tokens
            sentences[1].tokens shouldBe TemplateSentence(listOf(Keyword.asTemplateToken("When"))).tokens
        }

        @Test
        fun `omits an ignored line inside a block from the rendered sentence`() {
            val sentences = parseMethod("withIgnoredLineInBlock")
            sentences.shouldHaveSize(1)
            val templates = sentences[0].tokens.map { it.template }
            templates.shouldContain("thing")
            templates.shouldNotContain("somethingNoisy")
            templates.shouldNotContain("something")
        }

        private fun parseMethod(methodName: String): List<TemplateSentence> {
            val parser = createParserFor(classMethodNamed(methodName))
            val method = JavaWithIgnoreHint::class.java.findMethod(methodName)
            return parser.parse(method).sentences
        }
    }

    @Nested
    inner class ContainerChains {

        @Test
        fun `renders container chain prefix before call with arguments`() {
            val method = JavaWithContainerChains::class.java.findMethod("chainWithTrailingCall", JavaWithContainerChains.UseCase::class.java)
            val parser = createParserFor(classMethodNamed("chainWithTrailingCall"))
            val tokens = parser.parse(method).sentences.single().tokens
            tokens.shouldContain(SimpleTemplateToken("useCase:stub", setOf(ParameterValue)))
            tokens.map { it.template }.shouldContain("sends")
            tokens.map { it.template }.shouldNotContain("stub")
        }

        @Test
        fun `renders field container chain prefix`() {
            val method = JavaWithContainerChains::class.java.findMethod("fieldContainerChain")
            val parser = createParserFor(classMethodNamed("fieldContainerChain"))
            val tokens = parser.parse(method).sentences.single().tokens
            tokens.shouldContain(SimpleTemplateToken("heldCase:stub", setOf(FieldValue)))
            tokens.map { it.template }.shouldNotContain("stub")
        }

        @Test
        fun `bare chain with no trailing call renders as words`() {
            val method = JavaWithContainerChains::class.java.findMethod("bareChain", JavaWithContainerChains.UseCase::class.java)
            val parser = createParserFor(classMethodNamed("bareChain"))
            val templates = parser.parse(method).sentences.single().tokens.map { it.template }
            templates.shouldNotContain("useCase:stub")
            templates.shouldContain("use")
            templates.shouldContain("case")
        }

        @Test
        fun `unannotated member renders as words`() {
            val method = JavaWithContainerChains::class.java.findMethod("unannotatedMember", JavaWithContainerChains.UseCase::class.java)
            val parser = createParserFor(classMethodNamed("unannotatedMember"))
            val templates = parser.parse(method).sentences.single().tokens.map { it.template }
            templates.shouldNotContain("useCase:plain")
            templates.shouldContain("use")
            templates.shouldContain("case")
            templates.shouldContain("plain")
        }
    }

    @Nested
    inner class LocalVariables {

        private fun parse(name: String): ParsedMethod =
            createParserFor(classMethodNamed(name)).parse(JavaWithLocalVariables::class.java.findMethod(name))

        private fun ParsedMethod.templates(): List<List<String>> =
            sentences.map { sentence -> sentence.tokens.map { it.template }.filter { it.isNotBlank() } }

        @Test
        fun `method without a local renders every step`() {
            val parsed = parse("withoutALocalVariableEveryStepIsRendered")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(
                listOf("Given", "a", "name", "of", "Kensa"),
                listOf("When", "the", "greeting", "is", "built"),
                listOf("Then", "the", "greeting", "Hello, Kensa"),
            )
        }

        @Test
        fun `local in the middle renders as a sentence and later steps render`() {
            val parsed = parse("aLocalVariableInTheMiddle")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(
                listOf("Given", "a", "name", "of", "Kensa"),
                listOf("expected", "=", "Hello, Kensa"),
                listOf("When", "the", "greeting", "is", "built"),
                listOf("Then", "the", "greeting", "expected"),
            )
        }

        @Test
        fun `int local at the start renders`() {
            val parsed = parse("primitiveLocalAtTheStart")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(
                listOf("x", "=", "5"),
                listOf("When", "the", "greeting", "is", "built"),
            )
        }

        @Test
        fun `var local at the start renders`() {
            val parsed = parse("varLocalAtTheStart")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(
                listOf("x", "=", "5"),
                listOf("When", "the", "greeting", "is", "built"),
            )
        }

        @Test
        fun `final local at the start renders`() {
            val parsed = parse("finalLocalAtTheStart")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(
                listOf("x", "=", "5"),
                listOf("When", "the", "greeting", "is", "built"),
            )
        }

        @Test
        fun `lambda local at the start is left out and later steps render`() {
            val parsed = parse("lambdaLocalAtTheStart")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(
                listOf("When", "the", "greeting", "is", "built"),
            )
        }

        @Test
        fun `method reference local in the middle is left out and steps either side render`() {
            val parsed = parse("methodReferenceLocalInTheMiddle")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(
                listOf("Given", "a", "name", "of", "Kensa"),
                listOf("When", "the", "greeting", "is", "built"),
            )
        }

        @Test
        fun `local inside a lambda block does not stop later steps`() {
            val parsed = parse("localInsideALambdaBlock")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates().last() shouldBe listOf("When", "the", "greeting", "is", "built")
        }

        @Test
        fun `local inside a lambda local block leaves out the whole lambda`() {
            val parsed = parse("localInsideALambdaLocalBlock")

            parsed.parseErrors.shouldBeEmpty()
            parsed.templates() shouldBe listOf(
                listOf("When", "the", "greeting", "is", "built"),
            )
        }
    }

    private fun ignoringHighlightProperty(): FieldsEqualityCheckConfig = FieldsEqualityCheckConfig(propertiesToExclude = listOf(ElementDescriptor.PropertyElementDescriptor::class.propertyNamed("highlight")))
    private fun KClass<*>.propertyNamed(name: String): KProperty<*> = allProperties.find { it.name == name } ?: throw IllegalArgumentException("Property $name not found in class ${this.qualifiedName}")
    private fun classMethodNamed(name: String): (Java20Parser.MethodDeclarationContext) -> Boolean = { it.methodHeader()?.methodDeclarator()?.identifier()?.text == name }
    private fun interfaceMethodNamed(name: String): (Java20Parser.InterfaceMethodDeclarationContext) -> Boolean = { it.methodHeader()?.methodDeclarator()?.identifier()?.text == name }

    private fun createParserFor(isClassTest: (Java20Parser.MethodDeclarationContext) -> Boolean, isInterfaceTest: (Java20Parser.InterfaceMethodDeclarationContext) -> Boolean = { false }): MethodParser =
        MethodParser(
            ParserCache(),
            configuration,
            CompositeParserDelegate(
                configuration.sourceCode,
                listOf(
                    JavaParserDelegate(
                        isClassTest = isClassTest,
                        isInterfaceTest = isInterfaceTest,
                        configuration.antlrErrorListenerDisabled,
                        configuration.antlrPredicationMode,
                        configuration.sourceCode
                    )
                )
            )
        )

    companion object {
        @JvmStatic
        fun textBlocks() = listOf(
            arguments("closingDelimiterOnItsOwnLine", listOf("first\n  second")),
            arguments("closingDelimiterAfterText", listOf("first\n  second")),
            arguments("oneLineOfText", listOf("Hello, World!")),
            arguments("doubleQuotes", listOf("""{"greeting": "Hello, World!"}""")),
            arguments("quotesNextToDelimiters", listOf("\"an \"\" empty string, \\\"\"\" and say \\\"")),
            arguments("escapes", listOf("one \\\nline,\\ttabbed")),
            arguments("joined", listOf("\"a\\\"", "b")),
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