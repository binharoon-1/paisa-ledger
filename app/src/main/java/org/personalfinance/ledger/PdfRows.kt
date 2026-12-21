package org.personalfinance.ledger

import java.math.BigInteger
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("MM/dd/yy", Locale.US)

internal fun accounting(amount: BigInteger): String {
    val value = displayPkr(amount.abs())
    return if (amount.signum() < 0) "PKR  ($value)" else "PKR  $value"
}

internal fun StatementLine.pdfCells(): List<String> {
    val day = LocalDate.parse(date)
    val (label, group) = when (kind) {
        "OPENING" -> if (account.isBlank()) "Loans" to "Opening principal" else "Income" to "General"
        "LEND" -> "Loans" to "Loans Given"
        "BORROW" -> "Loans" to "Loans Received"
        "RECEIVE_REPAYMENT" -> "Loans" to "Loans Recovered"
        "MAKE_REPAYMENT" -> "Loans" to "Loans Repaid"
        "MAHAANA_GAIN" -> "Savings" to "Valuation gain"
        "MAHAANA_LOSS" -> "Savings" to "Valuation loss"
        else -> type to category
    }
    val description = listOf(person, if (kind == "OPENING") "Opening Balance" else note)
        .filter { it.isNotBlank() }.distinct().joinToString(" · ")
    return listOf(account.ifBlank { "—" }, day.monthValue.toString(), day.format(shortDate),
        label, group.ifBlank { "—" }, description.ifBlank { "—" }, accounting(amount))
}
