package quickstart

enum class LoanStatus { Approved, Declined }

data class LoanResult(val status: LoanStatus, val reference: String)

data class Applicant @JvmOverloads constructor(val name: String, val creditScore: Int, val amount: Int = 10_000)

class LoanService {
    @JvmOverloads
    fun process(applicant: Applicant, amount: Int = applicant.amount): LoanResult =
        if (applicant.creditScore >= 600) LoanResult(LoanStatus.Approved, "LN-1234")
        else LoanResult(LoanStatus.Declined, "LN-0000")
}
