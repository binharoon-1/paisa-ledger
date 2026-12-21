package org.personalfinance.ledger

import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth

internal val zero = BigInteger.ZERO

data class ReportPosting(
    val id: Long, val date: String, val kind: String, val note: String, val bucketId: String,
    val bucketKind: String, val label: String, val category: String, val amount: Long, val categoryId: String? = null, val createdAt: Long = 0, val accountType: String? = null
)

data class StatementTarget(val id: String, val label: String, val kind: String)

enum class PeriodMode(val label: String) {
    DAY("Day"), MONTH("Month"), CALENDAR("Calendar year"), FISCAL("Financial year"), CUSTOM("Custom")
}

data class ReportPeriod(val start: LocalDate, val end: LocalDate) {
    init { require(start < end) { "The end date must be on or after the start date." } }

    val label: String get() = "$start to ${end.minusDays(1)}"
    fun includes(date: String): Boolean = date >= start.toString() && date < end.toString()
}

fun reportPeriod(mode: PeriodMode, date: LocalDate, last: LocalDate, fiscalMonth: Int): ReportPeriod =
    when (mode) {
        PeriodMode.DAY -> ReportPeriod(date, date.plusDays(1))
        PeriodMode.MONTH -> YearMonth.from(date).let { ReportPeriod(it.atDay(1), it.plusMonths(1).atDay(1)) }
        PeriodMode.CALENDAR -> date.withDayOfYear(1).let { ReportPeriod(it, it.plusYears(1)) }
        PeriodMode.FISCAL -> LocalDate.of(date.year, fiscalMonth, 1).let {
            val start = if (date < it) it.minusYears(1) else it
            ReportPeriod(start, start.plusYears(1))
        }
        PeriodMode.CUSTOM -> ReportPeriod(date, last.plusDays(1))
    }

internal fun decimal(amount: BigInteger): String = BigDecimal(amount, 2).toPlainString()

internal fun Iterable<ReportPosting>.total(): BigInteger =
    fold(zero) { result, posting -> result + posting.amount.toBigInteger() }

internal data class ReportTotals(
    val income: BigInteger, val expense: BigInteger, val transfers: BigInteger,
    val loanPrincipalFlow: BigInteger, val netWorth: BigInteger,
    val savingsBalance: BigInteger, val savingsContributions: BigInteger, val valuation: BigInteger
)

internal fun totals(rows: List<ReportPosting>, period: ReportPeriod): ReportTotals {
    val accounts = rows.filter { it.bucketKind == "ACCOUNT" && period.includes(it.date) }
    val throughEnd = rows.filter { it.date < period.end.toString() }
    val savings = accounts.filter { it.accountType == "SAVINGS" }
    return ReportTotals(
        accounts.filter { it.kind == "INCOME" }.total(),
        -accounts.filter { it.kind == "EXPENSE" }.total(),
        -accounts.filter { it.kind == "TRANSFER" && it.amount < 0 }.total(),
        accounts.filter { it.kind in loanKinds }.total(),
        throughEnd.filter { it.bucketKind in wealthKinds }.total(),
        throughEnd.filter { it.accountType == "SAVINGS" }.total(),
        savings.filter { it.kind == "TRANSFER" }.total(),
        savings.filter { it.kind == "MAHAANA_GAIN" || it.kind == "MAHAANA_LOSS" }.total()
    )
}

private val loanKinds = setOf("LEND", "BORROW", "RECEIVE_REPAYMENT", "MAKE_REPAYMENT")
private val wealthKinds = setOf("ACCOUNT", "RECEIVABLE", "PAYABLE")

internal data class StatementLine(
    val date: String, val type: String, val details: String, val note: String,
    val amount: BigInteger, val balance: BigInteger?, val kind: String = "",
    val account: String = "", val category: String = "", val person: String = "",
    val entryId: Long = 0
)

internal data class Statement(
    val title: String, val period: ReportPeriod, val fiscalMonth: Int, val coverage: String,
    val opening: BigInteger?, val closing: BigInteger?, val lines: List<StatementLine>,
    val pdfOpenings: List<StatementLine> = emptyList()
)

internal fun buildStatement(
    rows: List<ReportPosting>, period: ReportPeriod, settings: LedgerSettings,
    target: StatementTarget? = null
): Statement {
    val scope = if (target == null) rows.filter { it.bucketKind == "ACCOUNT" }
        else rows.filter { it.bucketId == target.id }
    val multiplier = if (target?.kind == "PAYABLE") -BigInteger.ONE else BigInteger.ONE
    val start = period.start.toString()
    val opening = target?.let {
        scope.filter {
            it.date < start || (it.date == start && it.kind == "OPENING")
        }.total() * multiplier
    }
    var balance = opening
    // Keep structured labels for the PDF, even when the statement targets just one bucket.
    val entries = rows.groupBy { it.id }
    fun line(first: ReportPosting, type: String, details: String, movement: BigInteger): StatementLine {
        val entry = entries.getValue(first.id)
        val accounts = entry.filter { it.bucketKind == "ACCOUNT" }.sortedBy { it.amount }
        val person = entry.firstOrNull { it.bucketKind == "RECEIVABLE" || it.bucketKind == "PAYABLE" }
        val account = accounts.firstOrNull { it.bucketId == target?.id } ?: accounts.firstOrNull()
        val category = if (first.kind == "TRANSFER") {
            val other = accounts.firstOrNull { it != account }
            (if (movement.signum() > 0 && target != null) "From " else "To ") + other?.label.orEmpty()
        } else first.category
        return StatementLine(first.date, type, details, first.note, movement, balance, first.kind,
            account?.label.orEmpty(), category, person?.label.orEmpty(), first.id)
    }
    // Opening entries are not income or new movements in analytics and CSV.
    val pdfOpenings = scope.filter {
        it.kind == "OPENING" && period.includes(it.date) && (target == null || it.date == start)
    }.map { line(it, "Opening", "", it.amount.toBigInteger() * multiplier) }
    val lines = scope.filter { period.includes(it.date) && (it.kind != "OPENING" || (target != null && it.date > start)) }
        .groupBy { it.id }.values.map { postings ->
            val first = postings.first()
            val movement = if (target == null && first.kind == "TRANSFER")
                -postings.filter { it.amount < 0 }.total()
            else postings.total() * multiplier
            balance = balance?.plus(movement)
            val type = TransactionKind.entries.firstOrNull { it.name == first.kind }?.label ?: "Opening"
            val details = if (target == null) {
                val accountNames = if (first.kind == "TRANSFER") postings.sortedBy { it.amount }
                    .joinToString(" → ") { it.label } else first.label
                listOf(accountNames, first.category).filter(String::isNotBlank).joinToString(" · ")
            } else first.category
            line(first, type, details, movement)
        }
    val coverage = if (period.start.toString() < settings.date)
        "Ledger coverage starts ${settings.date}" else "Full ledger coverage"
    val title = when (target?.kind) {
        null -> "Transaction statement"
        "ACCOUNT" -> "Account statement · ${target.label}"
        else -> "Loan statement · ${target.label}"
    }
    return Statement(title, period, settings.fiscalMonth, coverage, opening, balance, lines, pdfOpenings)
}
