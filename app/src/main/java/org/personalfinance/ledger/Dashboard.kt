package org.personalfinance.ledger

import java.math.BigInteger
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

internal data class DashboardRequest(val selection: HomePeriod, val cutover: LocalDate, val today: LocalDate)
internal data class CashFlowSummary(
    val request: DashboardRequest, val period: ReportPeriod, val income: BigInteger,
    val expenses: BigInteger, val trends: HomeTrends, val leaders: Map<String, List<CategoryTotal>>
)

internal fun summarizeCashFlow(request: DashboardRequest, period: ReportPeriod, rows: List<ReportPosting>): CashFlowSummary {
    val trends = homeTrends(rows, request.selection, period)
    return CashFlowSummary(request, period, trends.income.fold(zero, BigInteger::add),
        trends.expenses.fold(zero, BigInteger::add), trends, topCashFlowCategories(rows, period))
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class Dashboard(repository: LedgerRepository, scope: CoroutineScope) {
    private val request = MutableStateFlow<DashboardRequest?>(null)
    fun select(value: DashboardRequest) { request.value = value }

    val summary = request.filterNotNull().flatMapLatest { key ->
        val latest = if (key.selection == HomePeriod.ALL)
            repository.lastEntryDate.map { it?.let(LocalDate::parse) ?: key.today }
        else flowOf(key.today)
        latest.map { key.selection.resolve(key.today, key.cutover, it) }.distinctUntilChanged()
            .flatMapLatest { period ->
                repository.cashFlow(period).map { rows -> summarizeCashFlow(key, period, rows) }
            }
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)
}
