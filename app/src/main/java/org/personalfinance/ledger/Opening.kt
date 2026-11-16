package org.personalfinance.ledger

import java.math.BigDecimal
import java.time.LocalDate

enum class Direction { RECEIVABLE, PAYABLE }

data class OpeningLoan(
    val name: String = "",
    val direction: Direction = Direction.RECEIVABLE,
    val amount: String = ""
)

data class OpeningAccount(val name: String = "", val type: String = "BANK", val amount: String = "")

data class OpeningDraft(
    val date: String = LocalDate.now().toString(),
    val fiscalMonth: String = "1",
    val accounts: List<OpeningAccount> = emptyList(),
    val loans: List<OpeningLoan> = emptyList()
)

data class OpeningPlan(
    val date: LocalDate,
    val fiscalMonth: Int,
    val accounts: List<AccountPrincipal>,
    val loans: List<Principal>
) {
    data class AccountPrincipal(val name: String, val type: String, val amount: Long)
    data class Principal(val name: String, val direction: Direction, val amount: Long)

    val netWorth: Long = (
        accounts.map { it.amount.toBigInteger() } +
            loans.map { signedPrincipal(it).toBigInteger() }
        ).reduceOrNull { total, amount -> total + amount }?.longValueExact() ?: 0
}

fun signedPrincipal(principal: OpeningPlan.Principal): Long =
    if (principal.direction == Direction.RECEIVABLE) principal.amount else -principal.amount

fun parsePaisa(input: String): Long {
    val value = input.trim()
    require(value.matches(Regex("[+-]?[0-9]{1,19}(\\.[0-9]{1,2})?"))) {
        "Enter a PKR amount with up to two decimal places."
    }
    return BigDecimal(value).movePointRight(2).longValueExact().also {
        require(it != Long.MIN_VALUE) { "Amount is out of range." }
    }
}

fun formatPkr(amount: Long): String = BigDecimal.valueOf(amount, 2).toPlainString()

fun reviewOpening(draft: OpeningDraft): OpeningPlan {
    val month = draft.fiscalMonth.toIntOrNull()
    require(month != null && month in 1..12) { "Enter a financial-year start month from 1 to 12." }
    val date = runCatching { LocalDate.parse(draft.date.trim()) }.getOrNull()
    require(date != null && date.year in 1..9999) { "Enter a date in YYYY-MM-DD format." }
    val accounts = draft.accounts.map {
        require(it.name.isNotBlank()) { "Enter a name for each opening account." }
        require(it.type in LookupGroup.ACCOUNT.types) { "Select an account type." }
        OpeningPlan.AccountPrincipal(it.name.trim(), it.type, parsePaisa(it.amount.ifBlank { "0" }))
    }
    val loans = draft.loans.map { loan ->
        val name = loan.name.trim()
        require(name.isNotEmpty()) { "Enter a name for each opening loan." }
        val amount = parsePaisa(loan.amount)
        require(amount > 0) { "Opening loan principal must be positive." }
        OpeningPlan.Principal(name, loan.direction, amount)
    }
    return OpeningPlan(date, month, accounts, loans)
}
