// Snippet source for kensa.dev/docs/quickstart/kotlin-quickstart.md §4 (chaining) and §5 (interactions)
package quickstart

import dev.kensa.Action
import dev.kensa.ActionContext
import dev.kensa.GivensContext
import dev.kensa.RenderedValue
import dev.kensa.StateCollector
import dev.kensa.junit.KensaTest
import dev.kensa.kotest.WithKotest
import dev.kensa.state.CapturedInteractionBuilder.Companion.from
import dev.kensa.state.Party
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import quickstart.LoanParties.Client
import quickstart.LoanParties.LoanProcessor

enum class LoanParties : Party {
    Client, LoanProcessor;

    override fun asString(): String = name
}

class KotlinChainAndInteractionsTest : KensaTest, WithKotest {

    @RenderedValue
    private val applicantName = "Alice"

    @RenderedValue
    private val requestedAmount = 10_000

    private val service = LoanService()
    private lateinit var applicant: Applicant
    private lateinit var result: LoanResult

    @Test
    fun canApproveLoanWithUnderwritingApproval() {
        given(aGoodCreditApplicantNamed(applicantName))
        and(anApprovalFromUnderwriting())

        whenever(theLoanServiceProcessesARequestFor(requestedAmount))

        then(theLoanResult()) { status shouldBe LoanStatus.Approved }
        and(theLoanReference()) { shouldStartWith("LN-") }
    }

    private fun aGoodCreditApplicantNamed(name: String) = Action<GivensContext> {
        applicant = Applicant(name, creditScore = 750)
    }

    private fun anApprovalFromUnderwriting() = Action<GivensContext> {
        // configure your underwriting stub here
    }

    // §5: Record Interactions
    private fun theLoanServiceProcessesARequestFor(amount: Int) = Action<ActionContext> { ctx ->
        ctx.interactions.capture(
            from(Client).to(LoanProcessor).with("process(${applicant.name})", "Loan Request")
        )

        result = service.process(applicant, amount)

        ctx.interactions.capture(
            from(LoanProcessor).to(Client).with(result, "Loan Result")
        )
    }

    private fun theLoanResult() = StateCollector { result }

    private fun theLoanReference() = StateCollector { result.reference }
}
