package dev.kensa.parse.kotlin

import dev.kensa.parse.Event
import dev.kensa.parse.Event.*
import dev.kensa.parse.LocatedEvent.IgnoreLines
import dev.kensa.parse.LocatedEvent.PathExpression.ContainerChainExpression
import dev.kensa.parse.kotlin.KotlinLexer.*
import dev.kensa.parse.kotlin.KotlinParser.ValueArgumentContext
import dev.kensa.parse.Location
import dev.kensa.parse.ParseContext
import dev.kensa.parse.ParseContext.Companion.asBooleanLiteral
import dev.kensa.parse.ParseContext.Companion.asCharacterLiteral
import dev.kensa.parse.ParseContext.Companion.asNote
import dev.kensa.parse.ParseContext.Companion.asEnterBodyExpression
import dev.kensa.parse.ParseContext.Companion.asEnterExpression
import dev.kensa.parse.ParseContext.Companion.asEnterStatement
import dev.kensa.parse.ParseContext.Companion.asNullLiteral
import dev.kensa.parse.ParseContext.Companion.asNumberLiteral
import dev.kensa.parse.ParseContext.Companion.asOperator
import dev.kensa.parse.ParseContext.Companion.asIgnoreHint
import dev.kensa.parse.ParseContext.Companion.asReplaceSentenceHint
import dev.kensa.parse.ParseContext.Companion.asStringLiteral
import dev.kensa.parse.ParserStateMachine
import dev.kensa.parse.ReplaceSentenceHintParser
import dev.kensa.parse.unwrapped
import org.antlr.v4.runtime.ParserRuleContext
import org.antlr.v4.runtime.tree.TerminalNode

internal class KotlinFunctionBodyParser(
    private val stateMachine: ParserStateMachine,
    private val parseContext: ParseContext,
    private val hintParser: ReplaceSentenceHintParser,
) : KotlinParserBaseListener() {

    private var replacedStatementDepth = 0
    private var skippingLocalDefinition = false
    private var renderableBody: RenderableBody? = null
    private var suppressedConstantMember: KotlinParser.SimpleIdentifierContext? = null
    private val suppressedContainerMembers = HashSet<KotlinParser.SimpleIdentifierContext>()
    private val suppressedMomentMarkings = HashSet<KotlinParser.SimpleIdentifierContext>()

    private class RenderableBody(
        val expression: KotlinParser.ExpressionContext,
        val start: ParserRuleContext,
        val suppressedCallee: KotlinParser.SimpleIdentifierContext?,
    )

    override fun enterEveryRule(ctx: ParserRuleContext) {}
    override fun exitEveryRule(ctx: ParserRuleContext) {}

    override fun enterLambdaLiteral(ctx: KotlinParser.LambdaLiteralContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(EnterLambda)
    }

    override fun exitLambdaLiteral(ctx: KotlinParser.LambdaLiteralContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(ExitLambda)
    }

    override fun enterInfixFunctionCall(ctx: KotlinParser.InfixFunctionCallContext) {
        if (replacedStatementDepth > 0) return
        with(parseContext) {
            val rhExpression = ctx.rangeExpression(1)
            if (rhExpression.matchesFixturesExpression()
                || rhExpression.matchesOutputsExpression()
                || rhExpression.matchesChainedCall()
            ) {
                stateMachine.apply(ctx.asEnterExpression())
            }
        }
    }

    override fun exitInfixFunctionCall(ctx: KotlinParser.InfixFunctionCallContext) {
        if (replacedStatementDepth > 0) return
        with(parseContext) {
            val rhExpression = ctx.rangeExpression(1)
            if (rhExpression.matchesFixturesExpression()
                || rhExpression.matchesOutputsExpression()
                || rhExpression.matchesChainedCall()
            ) {
                stateMachine.apply(ExitExpression)
            }
        }
    }

    override fun enterRangeExpression(ctx: KotlinParser.RangeExpressionContext) {
        if (replacedStatementDepth > 0) return
        with(parseContext) {
            when {
                ctx.matchesFixturesExpression() -> ctx.asFixture()
                ctx.matchesFixtureFactoryExpression() -> ctx.asFixtureFactory()
                ctx.matchesOutputsExpression() -> ctx.asOutputs()
                ctx.matchesRenderedValueMethodExpression() -> ctx.asRenderedValueMethodExpression()
                ctx.matchesChainedCall() -> ctx.asChainedCall()
                else -> null
            }?.also { stateMachine.apply(it) }
        }
    }

    override fun exitRangeExpression(ctx: KotlinParser.RangeExpressionContext) {
        if (replacedStatementDepth > 0) return
        with(parseContext) {
            if (ctx.matchesFixturesExpression()
                || ctx.matchesFixtureFactoryExpression()
                || ctx.matchesOutputsExpression()
                || ctx.matchesRenderedValueMethodExpression()
                || ctx.matchesChainedCall()
            ) {
                stateMachine.apply(ExitExpression)
            }
        }
    }

    override fun enterFunctionBody(ctx: KotlinParser.FunctionBodyContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(EnterMethod)
        renderableBody = ctx.asRenderableBody()
    }

    override fun exitFunctionBody(ctx: KotlinParser.FunctionBodyContext) {
        if (replacedStatementDepth > 0) return
        renderableBody = null
        stateMachine.apply(ExitMethod)
    }

    override fun enterBlock(ctx: KotlinParser.BlockContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(EnterBlock)
    }

    override fun exitBlock(ctx: KotlinParser.BlockContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(ExitBlock)
    }

    override fun enterStatement(ctx: KotlinParser.StatementContext) {
        if (replacedStatementDepth > 0) {
            replacedStatementDepth++
            return
        }
        if (ctx.isLocalFunctionOrLambda()) {
            replacedStatementDepth = 1
            skippingLocalDefinition = true
            return
        }
        ctx.asNote()?.also { stateMachine.apply(it) }
        stateMachine.apply(ctx.asEnterStatement())
        ctx.asReplaceSentenceHint()?.also { hint ->
            hintParser.emitEvents(hint, Location(ctx.start.line, ctx.start.charPositionInLine), stateMachine)
            replacedStatementDepth = 1
        }
    }

    private fun KotlinParser.StatementContext.isLocalFunctionOrLambda(): Boolean {
        val declaration = declaration() ?: return false
        if (declaration.functionDeclaration() != null) return true
        val initialiser = declaration.propertyDeclaration()?.expression()?.unwrapped()
        return initialiser is KotlinParser.LambdaLiteralContext || initialiser is KotlinParser.AnonymousFunctionContext
    }

    override fun exitStatement(ctx: KotlinParser.StatementContext) {
        if (replacedStatementDepth > 0) {
            replacedStatementDepth--
            if (replacedStatementDepth == 0) {
                if (skippingLocalDefinition) skippingLocalDefinition = false else stateMachine.apply(ExitStatement)
            }
            return
        }
        stateMachine.apply(ExitStatement)
    }

    override fun enterExpression(ctx: KotlinParser.ExpressionContext) {
        if (replacedStatementDepth > 0) return
        renderableBody?.takeIf { ctx === it.expression }?.let {
            stateMachine.apply(it.start.asEnterBodyExpression())
            return
        }
        return with(parseContext) {
            when {
                ctx.matchesFixturesExpression() -> ctx.asFixture()
                ctx.matchesFixtureFactoryExpression() -> ctx.asFixtureFactory()
                ctx.matchesOutputsExpression() -> ctx.asOutputs()
                ctx.matchesRenderedValueMethodExpression() -> ctx.asRenderedValueMethodExpression()
                ctx.matchesChainedCall() -> ctx.asChainedCall()
                else -> ctx.asEnterExpression()
            }?.also { stateMachine.apply(it) }
        }
    }

    override fun exitExpression(ctx: KotlinParser.ExpressionContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(ExitExpression)
    }

    override fun enterSimpleIdentifier(ctx: KotlinParser.SimpleIdentifierContext) {
        if (replacedStatementDepth > 0) return
        ctx.asIgnoreHint()?.also { lineCount ->
            stateMachine.apply(IgnoreLines(Location(ctx.start.line, ctx.start.charPositionInLine), lineCount))
        }
        if (ctx === renderableBody?.suppressedCallee) return
        // `(val id = userId) = user` binds `id` only; `userId` names a property of `user`, so it must not resolve against the test class.
        if (ctx.parent is KotlinParser.FullVariableDeclarationWithRenamingContext) return
        if (ctx === suppressedConstantMember) {
            suppressedConstantMember = null
            return
        }
        if (suppressedContainerMembers.remove(ctx)) return
        if (suppressedMomentMarkings.remove(ctx) || ctx.suppressesMomentMarking()) return
        with(parseContext) {
            stateMachine.apply(
                ctx.asContainerChainOrNull()
                    ?: ctx.asParameter()
                    ?: ctx.asField()
                    ?: ctx.asMethod()
                    ?: ctx.asExpandableSentence()?.let { expandable -> if (ctx.hasArguments()) expandable.asExpandableSentenceWithArguments() else expandable }
                    ?: ctx.asExpandableValue()?.let { expandable -> if (ctx.hasArguments()) expandable.asExpandableValueWithArguments() else expandable }
                    ?: ctx.asConstantReferenceOrNull()
                    ?: ctx.asIdentifier()
            )
        }
    }

    private fun KotlinParser.SimpleIdentifierContext.asContainerChainOrNull(): Event? {
        val primary = parent as? KotlinParser.PrimaryExpressionContext ?: return null
        val postfix = primary.parent as? KotlinParser.PostfixUnaryExpressionContext ?: return null
        val suffixes = postfix.postfixUnarySuffix()

        val members = mutableListOf<KotlinParser.SimpleIdentifierContext>()
        for ((index, suffix) in suffixes.withIndex()) {
            val navigationSuffix = suffix.navigationSuffix() ?: break
            if (navigationSuffix.memberAccessOperator().COLONCOLON() != null) break
            val member = navigationSuffix.simpleIdentifier() ?: break
            if (suffixes.getOrNull(index + 1)?.callSuffix() != null) break
            members.add(member)
        }
        if (members.isEmpty()) return null

        val type = with(parseContext) { containerChainTypeFor(text, members.first().text) } ?: return null
        suppressedContainerMembers.addAll(members)
        return ContainerChainExpression(Location(start.line, start.charPositionInLine), type, text, members.joinToString(".") { it.text })
    }

    // `action.marking(moment)` is plumbing for a `since` window, so it leaves the sentence when the
    // argument is a Moment property of the test class. Any other `marking(...)` renders as written.
    private fun KotlinParser.SimpleIdentifierContext.suppressesMomentMarking(): Boolean {
        if (text != "marking") return false
        val suffix = (parent as? KotlinParser.NavigationSuffixContext)?.parent as? KotlinParser.PostfixUnarySuffixContext ?: return false
        val suffixes = (suffix.parent as? KotlinParser.PostfixUnaryExpressionContext)?.postfixUnarySuffix() ?: return false
        val argument = suffixes.getOrNull(suffixes.indexOf(suffix) + 1)?.callSuffix()?.valueArguments()?.valueArgument()?.singleOrNull()
            ?.expression()?.singleSimpleIdentifier() ?: return false
        if (!parseContext.isMoment(argument.text)) return false
        suppressedMomentMarkings.add(argument)
        return true
    }

    private fun ParserRuleContext.singleSimpleIdentifier(): KotlinParser.SimpleIdentifierContext? {
        var ctx: ParserRuleContext = this
        while (ctx !is KotlinParser.SimpleIdentifierContext) {
            if (ctx.childCount != 1) return null
            ctx = ctx.getChild(0) as? ParserRuleContext ?: return null
        }
        return ctx
    }

    private fun KotlinParser.SimpleIdentifierContext.asConstantReferenceOrNull(): Event? {
        val primary = parent as? KotlinParser.PrimaryExpressionContext ?: return null
        val postfix = primary.parent as? KotlinParser.PostfixUnaryExpressionContext ?: return null
        if (postfix.postfixUnarySuffix().size != 1) return null
        val memberCtx = postfix.postfixUnarySuffix().single().navigationSuffix()?.simpleIdentifier() ?: return null
        return with(parseContext) { asConstantReference(memberCtx.text) }?.also { suppressedConstantMember = memberCtx }
    }

    override fun enterValueArgument(ctx: ValueArgumentContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(EnterValueArgument)
    }

    override fun exitValueArgument(ctx: ValueArgumentContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(ExitValueArgument)
    }

    override fun enterValueArguments(ctx: KotlinParser.ValueArgumentsContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(EnterValueArguments)
    }

    override fun exitValueArguments(ctx: KotlinParser.ValueArgumentsContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(ExitValueArguments)
    }

    override fun enterTypeArguments(ctx: KotlinParser.TypeArgumentsContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(EnterTypeArguments)
    }

    override fun exitTypeArguments(ctx: KotlinParser.TypeArgumentsContext) {
        if (replacedStatementDepth > 0) return
        stateMachine.apply(ExitTypeArguments)
    }

    override fun visitTerminal(node: TerminalNode) {
        if (replacedStatementDepth > 0) return
            with(node) {
                when (symbol.type) {
                    RPAREN, RCURL -> node.asNote()?.also { stateMachine.apply(it) }
                    ASSIGNMENT -> if (node.parent !is KotlinParser.FunctionBodyContext && node.parent !is KotlinParser.FullVariableDeclarationWithRenamingContext) stateMachine.apply(asOperator())
                    ARROW -> stateMachine.apply(asOperator())
                    BooleanLiteral -> stateMachine.apply(asBooleanLiteral())
                    CharacterLiteral -> stateMachine.apply(asCharacterLiteral())
                    LineStrText -> stateMachine.apply(asStringLiteral())
                    MultiLineStrText, MultiLineStringQuote, TRIPLE_QUOTE_CLOSE -> node.asRawStringText()?.also { stateMachine.apply(it) }
                    DoubleLiteral, FloatLiteral, HexLiteral, LongLiteral, IntegerLiteral, RealLiteral, UnsignedLiteral -> stateMachine.apply(asNumberLiteral())
                    NullLiteral -> stateMachine.apply(asNullLiteral())
                    LineStrRef, MultiLineStrRef -> stateMachine.apply(with(parseContext) { asStringTemplateReference() })
                }
            }
    }

    private fun KotlinParser.FunctionBodyContext.asRenderableBody(): RenderableBody? {
        val expression = expression() ?: return null
        val wrappingCall = expression.singleWrappingCall()
        if (wrappingCall != null && wrappingCall.delegatesToLambda()) return null
        return RenderableBody(
            expression = expression,
            start = wrappingCall?.firstValueArgument() ?: expression,
            suppressedCallee = wrappingCall?.callee(),
        )
    }

    private fun KotlinParser.ExpressionContext.singleWrappingCall(): KotlinParser.PostfixUnaryExpressionContext? {
        var ctx: ParserRuleContext = this
        while (ctx !is KotlinParser.PostfixUnaryExpressionContext) {
            if (ctx.childCount != 1) return null
            ctx = ctx.getChild(0) as? ParserRuleContext ?: return null
        }
        if (ctx.primaryExpression()?.simpleIdentifier() == null) return null
        return ctx.takeIf { it.postfixUnarySuffix().singleOrNull()?.callSuffix() != null }
    }

    private fun KotlinParser.PostfixUnaryExpressionContext.callee(): KotlinParser.SimpleIdentifierContext? =
        primaryExpression()?.simpleIdentifier()

    private fun KotlinParser.PostfixUnaryExpressionContext.delegatesToLambda(): Boolean =
        postfixUnarySuffix().singleOrNull()?.callSuffix()?.annotatedLambda() != null

    private fun KotlinParser.PostfixUnaryExpressionContext.firstValueArgument(): ValueArgumentContext? =
        postfixUnarySuffix().singleOrNull()?.callSuffix()?.valueArguments()?.valueArgument()?.firstOrNull()

    private fun KotlinParser.SimpleIdentifierContext.hasArguments(): Boolean {
        val callSuffix = when (val owner = parent) {
            is KotlinParser.PrimaryExpressionContext ->
                (owner.parent as? KotlinParser.PostfixUnaryExpressionContext)?.postfixUnarySuffix()?.firstOrNull()
            is KotlinParser.NavigationSuffixContext -> {
                val suffix = owner.parent as? KotlinParser.PostfixUnarySuffixContext
                val suffixes = (suffix?.parent as? KotlinParser.PostfixUnaryExpressionContext)?.postfixUnarySuffix()
                suffixes?.getOrNull(suffixes.indexOf(suffix) + 1)
            }
            else -> null
        }
        return callSuffix?.callSuffix()?.valueArguments()?.valueArgument()?.isNotEmpty() ?: false
    }
}
