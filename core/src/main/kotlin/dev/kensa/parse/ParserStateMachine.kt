package dev.kensa.parse

import dev.kensa.parse.Event.*
import dev.kensa.parse.LocatedEvent.*
import dev.kensa.parse.LocatedEvent.Literal.*
import dev.kensa.parse.LocatedEvent.PathExpression.*
import dev.kensa.parse.State.*
import dev.kensa.parse.State.WithAppendable.InExpandableWithArguments
import dev.kensa.parse.State.WithAppendable.InExpandableWithArgumentsParameter
import dev.kensa.parse.state.Matcher.Companion.any
import dev.kensa.parse.state.StateMachine
import dev.kensa.parse.state.StateMachineBuilder
import dev.kensa.parse.state.StateMachineBuilder.Companion.aStateMachine
import dev.kensa.sentence.SentenceBuilder
import dev.kensa.sentence.TemplateToken.ErrorTemplateToken
import dev.kensa.sentence.TemplateToken.Type.Indent
import dev.kensa.sentence.TemplateToken.Type.NewLine
import dev.kensa.sentence.TemplateSentence

internal class ParserStateMachine internal constructor(
    private val declarationLine: Int,
    private val createSentenceBuilder: (Boolean, Location) -> SentenceBuilder,
) {

    private val _sentences: MutableList<TemplateSentence> = ArrayList()
    val sentences: List<TemplateSentence>
        get() = _sentences

    private val _parseErrors: MutableList<ParseError> = ArrayList()
    val parseErrors: List<ParseError> get() = _parseErrors

    private var skipDepth: Int = 0
    private var discardingUntilStatement = false
    private var statementEntryState: State? = null
    private var currentStatementLocation: Location? = null
    private var currentStatementText: String? = null
    private var statementCallee: String? = null

    private val ignoredLines: MutableSet<Int> = HashSet()

    private lateinit var sentenceBuilder: SentenceBuilder

    private fun beginSentence(isNoteSentence: Boolean, location: Location) {
        sentenceBuilder = createSentenceBuilder(isNoteSentence, location).apply { ignoredLines = this@ParserStateMachine.ignoredLines }
    }

    private fun finishSentence() {
        val sentence = sentenceBuilder.build()
        val hasVisibleTokens = sentence.tokens.any { token -> token.types.none { it == NewLine || it == Indent } }
        if (hasVisibleTokens || sentence.lineNumber !in ignoredLines) {
            _sentences += sentence
        }
    }

    private fun beginOrContinueNoteSentence(location: Location) {
        if (!this::sentenceBuilder.isInitialized || !sentenceBuilder.isNoteBlock) {
            beginSentence(true, location)
        }
    }

    private fun finishNoteSentence() {
        if (this::sentenceBuilder.isInitialized && sentenceBuilder.isNoteBlock) {
            finishSentence()
        }
    }

    internal val stateMachine: StateMachine<State, Event> = aStateMachine {

        initialState = Start

        state<Start> {
            on<EnterMethod> { _, _ ->
                InMethod
            }
        }
        state<InMethod> {
            on<ExitMethod>(transitionTo(End))
            on<EnterBlock> { currentState, _ ->
                TestBlock(currentState)
            }
            on<EnterBodyExpression> { currentState, event ->
                beginSentence(false, event.location)
                InExpression(currentState)
            }
            on<EnterExpression> { currentState, _ ->
                ExpressionFn(currentState)
            }
            ignoreAll(any<Operator>())
        }
        state<ExpressionFn> {
            on<EnterExpression> { currentState, _ ->
                ExpressionFn(currentState)
            }
            on<Note> { currentState, event ->
                beginOrContinueNoteSentence(event.location)
                sentenceBuilder.append(event)
                currentState
            }
            on<ChainedCallExpression> { currentState, _ ->
                ExpressionFn(currentState)
            }
            on<ExitExpression> { currentState, _ ->
                currentState.parentState
            }
            on<EnterStatement> { currentState, event ->
                finishNoteSentence()
                beginSentence(false, event.location)
                InStatement(currentState)
            }
            ignoreUnknown()
        }
        state<TestBlock> {
            on<ExitBlock> { currentState, _ -> currentState.parentState }
            on<Note> { currentState, event ->
                beginOrContinueNoteSentence(event.location)
                sentenceBuilder.append(event)
                currentState
            }
            on<EnterStatement> { currentState, event ->
                finishNoteSentence()
                beginSentence(false, event.location)
                InStatement(currentState)
            }
        }
        state<InStatement> {
            on<ExitStatement> { currentState, _ ->
                if (currentState.didBegin) finishSentence()
                currentState.parentState
            }
            on<Note> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<RenderedValue> { currentState, event ->
                sentenceBuilder.append(event.location, event)
                InRenderedValueExpression(currentState)
            }
            on<ExpandableValue> { currentState, event ->
                sentenceBuilder.beginExpandableValue(event.location, event.name, event.style, event.headers)
                sentenceBuilder.finishExpandable()
                currentState
            }
            on<ExpandableValueWithArguments> { currentState, event ->
                sentenceBuilder.beginExpandableValue(event.location, event.name, event.style, event.headers)
                InExpandableWithArguments(currentState, event.location, event.name, emptyList())
            }
            on<EnterExpression> { currentState, _ ->
                InExpression(currentState)
            }
            on<EnterMethodInvocation> { currentState, _ ->
                InMethodInvocation(currentState)
            }
            on<Operator> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<Identifier> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<ConstantReference> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<Field> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<Parameter> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<FixturesExpression> { currentState, event ->
                sentenceBuilder.appendFixturesValue(event.location, event.name, event.path)
                InFixturesExpression(currentState)
            }
            on<FixtureFactoryExpression> { currentState, event ->
                sentenceBuilder.appendFixtureFactoryValue(event.location, event.key, event.argExpr, event.path)
                InFixturesExpression(currentState)
            }
            on<OutputsByNameExpression> { currentState, event ->
                sentenceBuilder.appendOutputsByNameValue(event.location, event.name, event.path)
                InOutputsExpression(currentState)
            }
            on<OutputsByKeyExpression> { currentState, event ->
                sentenceBuilder.appendOutputsByKeyValue(event.location, event.name, event.path)
                InOutputsExpression(currentState)
            }
            on<ChainedCallExpression> { currentState, event ->
                sentenceBuilder.append(event)

                InChainedCallExpression(currentState)
            }
            on<ContainerChainExpression> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
        }
        state<InFixturesExpression> {
            on<ExitExpression> { currentState, _ ->
                currentState.parentState
            }
            onAny(
                FixturesExpression::class,
                FixtureFactoryExpression::class,
                EnterExpression::class,
                ChainedCallExpression::class,
                RenderedValue::class,
                OutputsByNameExpression::class,
                OutputsByKeyExpression::class
            ) { currentState, _ -> InFixturesExpression(currentState) }
            ignoreUnknown()
        }
        state<InOutputsExpression> {
            on<ExitExpression> { currentState, _ ->
                currentState.parentState
            }
            onAny(
                OutputsByNameExpression::class,
                OutputsByKeyExpression::class,
                EnterExpression::class,
                ChainedCallExpression::class,
                RenderedValue::class,
                FixturesExpression::class,
                FixtureFactoryExpression::class
            ) { currentState, _ -> InOutputsExpression(currentState) }
            ignoreUnknown()
        }
        state<InChainedCallExpression> {
            on<ExitExpression> { currentState, _ ->
                currentState.parentState
            }
            on<ChainedCallExpression> { currentState, _ ->
                InChainedCallExpression(currentState)
            }
            ignoreUnknown()
        }
        state<InLambda> {
            on<Note> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<ExitBlock> { currentState, _ -> currentState.parentState }
            on<ExitLambda> { currentState, _ -> currentState.parentState }
            on<EnterStatement> { currentState, _ ->
                if (currentState.isPollingBlock) sentenceBuilder.beginPollingStep()
                InStatement(currentState, didBegin = false)
            }
        }
        state<InRenderedValueExpression> {
            on<ExitExpression> { currentState, _ ->
                currentState.parentState
            }
            onAny(
                RenderedValue::class,
                EnterExpression::class,
                ChainedCallExpression::class,
                FixturesExpression::class,
                FixtureFactoryExpression::class,
                OutputsByKeyExpression::class,
                OutputsByNameExpression::class
            ) { currentState, _ -> InRenderedValueExpression(currentState) }
            ignoreUnknown()
        }
        state<InExpression> {
            on<Note> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<EnterBlock> { currentState, _ ->
                InLambda(currentState, isPollingBlock = isPollingBlockLambda(currentState))
            }
            on<EnterLambda> { currentState, _ ->
                InLambda(currentState, isPollingBlock = isPollingBlockLambda(currentState))
            }
            on<EnterStatement> { currentState, _ ->
                InStatement(currentState)
            }
            on<EnterExpression> { currentState, _ ->
                InExpression(currentState)
            }
            on<ExitExpression> { currentState, _ ->
                currentState.parentState.also { if (it is InMethod) finishSentence() }
            }
            on<RenderedValue> { currentState, event ->
                sentenceBuilder.append(event.location, event)
                InRenderedValueExpression(currentState)
            }
            on<ExpandableValue> { currentState, event ->
                sentenceBuilder.beginExpandableValue(event.location, event.name, event.style, event.headers)
                sentenceBuilder.finishExpandable()
                currentState
            }
            on<ExpandableValueWithArguments> { currentState, event ->
                sentenceBuilder.beginExpandableValue(event.location, event.name, event.style, event.headers)
                InExpandableWithArguments(currentState, event.location, event.name, emptyList())
            }
            on<ChainedCallExpression> { currentState, event ->
                sentenceBuilder.append(event)
                InChainedCallExpression(currentState)
            }
            on<ContainerChainExpression> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<FixturesExpression> { currentState, event ->
                sentenceBuilder.appendFixturesValue(event.location, event.name, event.path)
                InFixturesExpression(currentState)
            }
            on<FixtureFactoryExpression> { currentState, event ->
                sentenceBuilder.appendFixtureFactoryValue(event.location, event.key, event.argExpr, event.path)
                InFixturesExpression(currentState)
            }
            on<OutputsByNameExpression> { currentState, event ->
                sentenceBuilder.appendOutputsByNameValue(event.location, event.name, event.path)
                InOutputsExpression(currentState)
            }
            on<OutputsByKeyExpression> { currentState, event ->
                sentenceBuilder.appendOutputsByKeyValue(event.location, event.name, event.path)
                InOutputsExpression(currentState)
            }
            on<Identifier> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<ConstantReference> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<EnterTypeArguments> { currentState, _ ->
                InTypeArguments(currentState)
            }
            on<Parameter> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<Field> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<Method> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<ExpandableSentence> { currentState, event ->
                sentenceBuilder.beginExpandableSentence(event.location, event.name, event.sentences)
                sentenceBuilder.finishExpandable()
                currentState
            }
            on<ExpandableSentenceWithArguments> { currentState, event ->
                sentenceBuilder.beginExpandableSentence(event.location, event.name, event.sentences)
                InExpandableWithArguments(currentState, event.location, event.name, event.sentences)
            }
            on<CharacterLiteral> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<NullLiteral> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<BooleanLiteral> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<StringLiteral> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<MultilineString> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<NumberLiteral> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<Operator> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            ignoreAll(
                any<EnterValueArgument>(),
                any<ExitValueArgument>(),
                any<EnterValueArguments>(),
                any<ExitValueArguments>()
            )
        }
        state<InExpandableWithArgumentsParameter> {
            on<ExitValueArgument> { currentState, _ ->
                currentState.parentState
            }
            on<EnterValueArguments> { currentState, _ ->
                InExpandableWithArgumentsParameter(currentState)
            }
            on<ExitValueArguments> { currentState, _ ->
                currentState.parentState
            }

            registerAppendableEvents()

            ignoreUnknown()
        }
        state<InExpandableWithArguments> {
            on<EnterValueArguments> { currentState, _ ->
                InExpandableWithArgumentsParameter(currentState)
            }
            on<EnterValueArgument> { currentState, _ ->
                InExpandableWithArgumentsParameter(currentState)
            }
            on<ExitValueArguments> { currentState, _ ->
                sentenceBuilder.finishExpandable(currentState.parameterEvents)
                currentState.parentState
            }

            registerAppendableEvents()

            ignoreUnknown()
        }
        state<InTypeArguments> {
            on<ExitTypeArguments> { currentState, _ ->
                currentState.parentState
            }
            ignoreAll(any<Identifier>(), any<ConstantReference>())
        }
        state<InMethodInvocation> {
            on<ExitMethodInvocation> { currentState, _ ->
                currentState.parentState.also {
                    if (it is InMethodInvocation && it.didBegin) finishSentence()
                }
            }
            on<Note> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<RenderedValue> { currentState, event ->
                sentenceBuilder.append(event.location, event)
                InRenderedValueExpression(currentState)
            }
            on<ExpandableValue> { currentState, event ->
                sentenceBuilder.beginExpandableValue(event.location, event.name, event.style, event.headers)
                sentenceBuilder.finishExpandable()
                currentState
            }
            on<ExpandableValueWithArguments> { currentState, event ->
                sentenceBuilder.beginExpandableValue(event.location, event.name, event.style, event.headers)
                InExpandableWithArguments(currentState, event.location, event.name, emptyList())
            }
            on<ChainedCallExpression> { currentState, event ->
                sentenceBuilder.append(event)

                InChainedCallExpression(currentState)
            }
            on<ContainerChainExpression> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<FixturesExpression> { currentState, event ->
                sentenceBuilder.appendFixturesValue(event.location, event.name, event.path)
                InFixturesExpression(currentState)
            }
            on<FixtureFactoryExpression> { currentState, event ->
                sentenceBuilder.appendFixtureFactoryValue(event.location, event.key, event.argExpr, event.path)
                InFixturesExpression(currentState)
            }
            on<OutputsByNameExpression> { currentState, event ->
                sentenceBuilder.appendOutputsByNameValue(event.location, event.name, event.path)
                InOutputsExpression(currentState)
            }
            on<OutputsByKeyExpression> { currentState, event ->
                sentenceBuilder.appendOutputsByKeyValue(event.location, event.name, event.path)
                InOutputsExpression(currentState)
            }
            on<Identifier> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<ConstantReference> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<Field> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<Parameter> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<Method> { currentState, event ->
                sentenceBuilder.append(event)
                currentState
            }
            on<ExpandableSentence> { currentState, event ->
                sentenceBuilder.beginExpandableSentence(event.location, event.name, event.sentences)
                sentenceBuilder.finishExpandable()
                currentState
            }
            on<ExpandableSentenceWithArguments> { currentState, event ->
                sentenceBuilder.beginExpandableSentence(event.location, event.name, event.sentences)
                InExpandableWithArguments(currentState, event.location, event.name, event.sentences)
            }
            on<EnterExpression> { currentState, _ ->
                InExpression(currentState)
            }
            ignoreAll(any<ExitValueArguments>())
        }
    }

    private fun isPollingBlockLambda(currentState: InExpression): Boolean =
        statementCallee in POLLING_BLOCK_CALLEES && currentState.parentState.let { it is InStatement && it.didBegin }

    private fun <T : WithAppendable> StateMachineBuilder<State, Event>.TransitionsBuilder<T>.registerAppendableEvents() {
        on<NullLiteral> { currentState, event ->
            currentState.apply { append(event) }
        }
        on<FixturesExpression> { currentState, event ->
            currentState.append(event)
            InFixturesExpression(currentState)
        }
        on<FixtureFactoryExpression> { currentState, event ->
            currentState.append(event)
            InFixturesExpression(currentState)
        }
        on<OutputsByNameExpression> { currentState, event ->
            currentState.append(event)
            InOutputsExpression(currentState)
        }
        on<OutputsByKeyExpression> { currentState, event ->
            sentenceBuilder.appendOutputsByKeyValue(event.location, event.name, event.path)
            InOutputsExpression(currentState)
        }
        on<BooleanLiteral> { currentState, event ->
            currentState.apply { append(event) }
        }
        on<NumberLiteral> { currentState, event ->
            currentState.apply { append(event) }
        }
        on<StringLiteral> { currentState, event ->
            currentState.apply { append(event) }
        }
        on<Identifier> { currentState, event ->
            currentState.apply { append(event) }
        }
        on<ConstantReference> { currentState, event ->
            currentState.apply { append(event) }
        }
        on<Method> { currentState, event ->
            currentState.apply { append(event) }
        }
        on<Field> { currentState, event ->
            currentState.apply { append(event) }
        }
        on<Parameter> { currentState, event ->
            currentState.apply { append(event) }
        }
        on<Operator> { currentState, event ->
            currentState.apply { append(event) }
        }
        on<ChainedCallExpression> { currentState, event ->
            currentState.append(event)
            InChainedCallExpression(currentState)
        }
        on<ContainerChainExpression> { currentState, event ->
            currentState.apply { append(event) }
        }
    }

    internal fun apply(event: Event) {
        if (skipDepth > 0) {
            handleSkipping(event)
            return
        }
        if (isDiscarded(event)) return
        if (event is IgnoreLines) {
            val from = event.location.lineNumber
            (from until from + event.count).forEach { ignoredLines.add(it) }
            return
        }
        if (event is EnterStatement) {
            statementEntryState = stateMachine.state
            if (stateMachine.state.isBetweenStatements() || stateMachine.state is ExpressionFn) {
                currentStatementLocation = event.location
                currentStatementText = event.sourceText
            }
            if (stateMachine.state is TestBlock || stateMachine.state is ExpressionFn) statementCallee = null
        }
        if (event is Identifier && statementCallee == null) statementCallee = event.name
        try {
            stateMachine.apply(event)
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.name
            if (event !is EnterStatement && stateMachine.state.isBetweenStatements()) {
                val location = (event as? LocatedEvent)?.location
                _parseErrors += ParseError(location?.lineNumber ?: declarationLine, UNPARSABLE_STATEMENT, location?.linePosition, msg)
                _sentences += errorPlaceholderSentence(location)
                discardingUntilStatement = true
            } else {
                _parseErrors += ParseError(currentStatementLocation?.lineNumber ?: declarationLine, readableMessage(currentStatementText), currentStatementLocation?.linePosition, msg)
                skipDepth = 1
            }
        }
    }

    private fun readableMessage(statementText: String?): String {
        val text = statementText?.replace(WHITESPACE, " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return UNPARSABLE_STATEMENT
        return "Could not parse: " + if (text.length > MAX_STATEMENT_TEXT) text.take(MAX_STATEMENT_TEXT) + "…" else text
    }

    private fun handleSkipping(event: Event) {
        when (event) {
            is EnterStatement -> skipDepth++
            is ExitStatement -> {
                skipDepth--
                if (skipDepth == 0) {
                    statementEntryState?.let { stateMachine.resetState(it) }
                    _sentences += errorPlaceholderSentence(currentStatementLocation)
                }
            }
            else -> { /* ignore */ }
        }
    }

    private fun isDiscarded(event: Event): Boolean {
        if (!discardingUntilStatement) return false
        val endsDiscarding = event is EnterStatement || event is ExitBlock || event is ExitMethod
        if (endsDiscarding) discardingUntilStatement = false
        return !endsDiscarding
    }

    private fun State.isBetweenStatements() = this is TestBlock || this is InMethod || this is Start || this is End

    private fun errorPlaceholderSentence(location: Location?): TemplateSentence {
        val lineNumber = location?.lineNumber ?: declarationLine.coerceAtLeast(0)
        return TemplateSentence(listOf(ErrorTemplateToken(UNPARSABLE_STATEMENT)), lineNumber)
    }

    companion object {
        private const val UNPARSABLE_STATEMENT = "Could not parse this statement"

        private val WHITESPACE = Regex("\\s+")
        private const val MAX_STATEMENT_TEXT = 120
        private val POLLING_BLOCK_CALLEES = setOf("thenEventually", "andEventually", "thenContinually", "andContinually")
    }
}