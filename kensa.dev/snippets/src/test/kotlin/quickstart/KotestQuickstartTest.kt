// Snippet source for new kensa.dev/docs/quickstart/kotest-quickstart.md
package quickstart

import dev.kensa.Action
import dev.kensa.ActionContext
import dev.kensa.GivensContext
import dev.kensa.RenderedValue
import dev.kensa.StateCollector
import dev.kensa.kotest.KensaTest
import dev.kensa.kotest.WithKotest
import io.kotest.matchers.shouldBe

class KotestQuickstartTest : KensaTest(), WithKotest {

    @RenderedValue
    private val applicantName = "Alice"

    @RenderedValue
    private val requestedAmount = 10_000

    private val service = LoanService()
    private lateinit var applicant: Applicant
    private lateinit var result: LoanResult

    @Test
    fun canApproveLoanForApplicantWithGoodCredit() {
        given(aGoodCreditApplicantNamed(applicantName))
        whenever(theLoanServiceProcessesARequestFor(requestedAmount))
        then(theLoanResult()) { status shouldBe LoanStatus.Approved }
    }

    @Test
    fun canDeclineLoanForApplicantWithPoorCredit() {
        given(aPoorCreditApplicantNamed(applicantName))
        whenever(theLoanServiceProcessesARequestFor(requestedAmount))
        then(theLoanResult()) { status shouldBe LoanStatus.Declined }
    }

    // --- Givens ---

    private fun aGoodCreditApplicantNamed(name: String) = Action<GivensContext> {
        applicant = Applicant(name, creditScore = 750)
    }

    private fun aPoorCreditApplicantNamed(name: String) = Action<GivensContext> {
        applicant = Applicant(name, creditScore = 300)
    }

    // --- Action ---

    private fun theLoanServiceProcessesARequestFor(amount: Int) = Action<ActionContext> {
        result = service.process(applicant, amount)
    }

    // --- State ---

    private fun theLoanResult() = StateCollector { result }
}
