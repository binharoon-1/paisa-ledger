package org.personalfinance.ledger

import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal data class HomeTrends(val income: List<BigInteger>, val expenses: List<BigInteger>)

internal fun homeTrends(
    rows: List<ReportPosting>, selection: HomePeriod, period: ReportPeriod,
    zone: ZoneId = ZoneId.systemDefault()
): HomeTrends {
    val firstMonth = YearMonth.from(period.start)
    val months = ChronoUnit.MONTHS.between(firstMonth, YearMonth.from(period.end.minusDays(1))).toInt() + 1
    val yearly = selection == HomePeriod.ALL && months > 36
    val size = when (selection) {
        HomePeriod.TODAY -> 24
        HomePeriod.MONTH -> ChronoUnit.DAYS.between(period.start, period.end).toInt()
        HomePeriod.YEAR -> 12
        HomePeriod.ALL -> if (yearly) period.end.minusDays(1).year - period.start.year + 1 else months
    }
    val income = MutableList(size) { zero }
    val expenses = MutableList(size) { zero }
    for (row in rows) {
        if (row.bucketKind != "ACCOUNT" || row.kind !in setOf("INCOME", "EXPENSE") || !period.includes(row.date)) continue
        val date = LocalDate.parse(row.date)
        val index = when (selection) {
            HomePeriod.TODAY -> Instant.ofEpochMilli(row.createdAt).atZone(zone).hour
            HomePeriod.MONTH -> date.dayOfMonth - 1
            HomePeriod.YEAR -> date.monthValue - 1
            HomePeriod.ALL -> if (yearly) date.year - period.start.year
                else ChronoUnit.MONTHS.between(firstMonth, YearMonth.from(date)).toInt()
        }
        if (row.kind == "INCOME") income[index] += row.amount.toBigInteger()
        else expenses[index] -= row.amount.toBigInteger()
    }
    return HomeTrends(income, expenses)
}


internal data class CategoryTotal(val label: String, val amount: BigInteger)

internal fun topCashFlowCategories(rows: List<ReportPosting>, period: ReportPeriod): Map<String, List<CategoryTotal>> =
    rows.filter {
        it.bucketKind == "ACCOUNT" && (it.kind == "INCOME" || it.kind == "EXPENSE") && period.includes(it.date)
    }.groupBy { it.kind }.mapValues { (_, postings) ->
        postings.groupBy { it.categoryId ?: it.category }.values.map { category ->
            CategoryTotal(category.first().category.ifBlank { "Uncategorized" }, category.total())
        }.sortedWith(compareByDescending<CategoryTotal> { it.amount.abs() }.thenBy { it.label }).take(3)
    }
