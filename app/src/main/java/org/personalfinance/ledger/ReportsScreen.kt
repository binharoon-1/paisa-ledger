package org.personalfinance.ledger

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.math.BigInteger
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ReportsScreen(repository: LedgerRepository, settings: LedgerSettings) {
    val rows by repository.reportPostings.collectAsStateWithLifecycle(null)
    val targets by repository.statementTargets.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableStateOf(PeriodMode.MONTH) }
    var anchor by rememberSaveable { mutableStateOf(maxOf(LocalDate.now().toString(), settings.date)) }
    var last by rememberSaveable { mutableStateOf(anchor) }
    var showStatement by rememberSaveable { mutableStateOf(false) }
    var statementKind by rememberSaveable { mutableStateOf("") }
    var targetId by rememberSaveable { mutableStateOf("") }
    var fiscalError by remember { mutableStateOf<String?>(null) }
    Choice("Period", mode.name, PeriodMode.entries.map { it.name to it.label }) { mode = PeriodMode.valueOf(it) }
    OpeningField(if (mode == PeriodMode.CUSTOM) "From (YYYY-MM-DD)" else "Date in period (YYYY-MM-DD)", anchor) { anchor = it }
    if (mode == PeriodMode.CUSTOM) OpeningField("Through (YYYY-MM-DD)", last) { last = it }
    if (mode == PeriodMode.FISCAL) {
        Choice("Financial year starts", settings.fiscalMonth.toString(),
            java.time.Month.entries.map { it.value.toString() to it.getDisplayName(
                java.time.format.TextStyle.FULL, java.util.Locale.getDefault()
            ) }
        ) { month ->
            scope.launch {
                try {
                    repository.setFiscalMonth(month.toInt())
                    fiscalError = null
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    fiscalError = "Could not update the financial year."
                }
            }
        }
        fiscalError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    val period = remember(mode, anchor, last, settings.fiscalMonth) {
        runCatching {
            val date = LocalDate.parse(anchor.trim())
            val end = if (mode == PeriodMode.CUSTOM) LocalDate.parse(last.trim()) else date
            require(date.year in 2..9998 && end.year in 2..9998)
            reportPeriod(mode, date, end, settings.fiscalMonth)
        }.getOrNull()
    }
    if (period == null) {
        Text("Enter a valid date or date range.", color = MaterialTheme.colorScheme.error)
        return
    }
    val postings = rows ?: run {
        CircularProgressIndicator()
        return
    }
    Text(period.label, style = MaterialTheme.typography.titleLarge)
    if (period.start.toString() < settings.date) Text("Ledger coverage starts ${settings.date}.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HomeControl("Analytics", selected = !showStatement) { showStatement = false }
        HomeControl("Statements", selected = showStatement) { showStatement = true }
    }
    if (showStatement) {
        Choice("Statement", targetId, listOf("" to "Transactions") +
            targets.map { it.id to it.label }) { targetId = it }
        val target = targets.firstOrNull { it.id == targetId }
        if (target == null) {
            Choice("Transaction type", statementKind, listOf("" to "All transaction types") +
                TransactionKind.entries.map { it.name to it.label }) { statementKind = it }
        }
        val statement = remember(postings, period, settings, target, statementKind) {
            val filtered = if (target == null && statementKind.isNotEmpty())
                postings.filter { it.kind == statementKind } else postings
            val result = buildStatement(filtered, period, settings, target)
            if (target == null && statementKind.isNotEmpty())
                result.copy(title = "${result.title} · ${TransactionKind.valueOf(statementKind).label}")
            else result
        }
        StatementView(statement)
    } else Analytics(postings, period, mode, settings)
}

@Composable
private fun Analytics(rows: List<ReportPosting>, period: ReportPeriod, mode: PeriodMode, settings: LedgerSettings) {
    val values = remember(rows, period) { totals(rows, period) }
    val prior = remember(rows, period, mode, settings) {
        val previous = if (mode == PeriodMode.CUSTOM) ReportPeriod(period.start.minusYears(1), period.end.minusDays(1).minusYears(1).plusDays(1))
            else reportPeriod(mode, period.start.minusYears(1), period.start, settings.fiscalMonth)
        val coveredDays = java.time.temporal.ChronoUnit.DAYS.between(
            maxOf(previous.start, LocalDate.parse(settings.date)), previous.end)
        previous to if (coveredDays > 0) totals(rows, previous) else null
    }
    FinanceTile("Income less expenses", period.label, "PKR ${displayPkr(values.income - values.expense)}", highlighted = true)
    FinanceTile("Income", "", "PKR ${displayPkr(values.income)}")
    FinanceTile("Expenses", "", "PKR ${displayPkr(values.expense)}")
    Text("Transfers PKR ${displayPkr(values.transfers)}")
    Text("Net loan principal cash flow PKR ${displayPkr(values.loanPrincipalFlow)}")
    Text("Closing net worth PKR ${displayPkr(values.netWorth)}")
    Text("Savings balance PKR ${displayPkr(values.savingsBalance)}")
    Text("Savings net contributions PKR ${displayPkr(values.savingsContributions)}")
    Text("Savings net valuation change PKR ${displayPkr(values.valuation)}")
    prior.second?.let {
        Text("Prior year · ${prior.first.label}")
        if (prior.first.start.toString() < settings.date) Text("Prior year has partial ledger coverage.")
        Text("Income PKR ${displayPkr(it.income)} · Expenses PKR ${displayPkr(it.expense)}")
    } ?: Text("The comparable prior-year period is outside ledger coverage.")

    var chart by rememberSaveable { mutableStateOf("Income and expenses") }
    var drill by remember(period, chart) { mutableStateOf<Int?>(null) }
    Choice("Chart", chart, listOf("Income and expenses", "Expense categories", "Net worth", "Savings")
        .map { it to it }) { chart = it }
    val bars = remember(rows, period, chart) { chartBars(rows, period, chart) }
    val peak = bars.maxOfOrNull { it.amount.abs() }?.takeUnless { it == zero } ?: BigInteger.ONE
    if (bars.isEmpty()) Text("No data to chart for this period.")
    bars.forEachIndexed { index, bar ->
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().glass().clickable { drill = if (drill == index) null else index }.padding(10.dp)) {
            Column(Modifier.fillMaxWidth()) {
                Text("${bar.label} · PKR ${displayPkr(bar.amount)}")
                Box(Modifier.fillMaxWidth((bar.amount.abs().toDouble() / peak.toDouble()).toFloat().coerceIn(0f, 1f))
                    .height(8.dp).background(if (bar.amount.signum() < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary))
            }
        }
        if (drill == index) {
            if (bar.rows.isEmpty()) Text("No movements in this period.")
            bar.rows.groupBy { it.id }.values.forEach { postings ->
                val row = postings.first()
                val label = TransactionKind.entries.firstOrNull { it.name == row.kind }?.label ?: "Opening"
                Text("${row.date} · $label · PKR ${displayPkr(postings.total())}")
            }
        }
    }
}

private data class ChartBar(val label: String, val amount: BigInteger, val rows: List<ReportPosting>)

private fun chartBars(rows: List<ReportPosting>, period: ReportPeriod, chart: String): List<ChartBar> {
    val accountRows = rows.filter { it.bucketKind == "ACCOUNT" && period.includes(it.date) }
    if (chart == "Expense categories") return accountRows.filter { it.kind == "EXPENSE" }
        .groupBy { it.category.ifBlank { "Uncategorized" } }.map { (label, list) -> ChartBar(label, -list.total(), list) }
        .sortedByDescending { it.amount }
    if (chart == "Savings") {
        val savings = rows.filter { it.accountType == "SAVINGS" && it.date < period.end.toString() }
        val contributions = savings.filter { period.includes(it.date) && it.kind == "TRANSFER" }
        val valuation = savings.filter { period.includes(it.date) && it.kind in setOf("MAHAANA_GAIN", "MAHAANA_LOSS") }
        return listOf(ChartBar("Closing balance", savings.total(), savings),
            ChartBar("Net contributions", contributions.total(), contributions),
            ChartBar("Net valuation change", valuation.total(), valuation))
    }
    val months = generateSequence(period.start.withDayOfMonth(1)) { it.plusMonths(1) }
        .takeWhile { it < period.end }.toList()
    val daily = java.time.temporal.ChronoUnit.DAYS.between(period.start, period.end) <= 31
    val monthly = months.size <= 24
    val slices = if (daily) generateSequence(period.start) { it.plusDays(1) }.takeWhile { it < period.end }.toList()
    else if (monthly) months else generateSequence(period.start.withDayOfYear(1)) { it.plusYears(1) }
        .takeWhile { it < period.end }.toList()
    return slices.flatMap { start ->
        val end = minOf(if (daily) start.plusDays(1) else if (monthly) start.plusMonths(1) else start.plusYears(1), period.end)
        val part = ReportPeriod(maxOf(start, period.start), end)
        val label = if (daily) start.toString() else if (monthly) start.toString().take(7) else start.year.toString()
        if (chart == "Net worth") {
            val wealth = rows.filter { it.date < end.toString() && it.bucketKind in setOf("ACCOUNT", "RECEIVABLE", "PAYABLE") }
            listOf(ChartBar(label, wealth.total(), wealth))
        } else {
            val income = accountRows.filter { it.kind == "INCOME" && part.includes(it.date) }
            val expense = accountRows.filter { it.kind == "EXPENSE" && part.includes(it.date) }
            listOf(ChartBar("$label income", income.total(), income), ChartBar("$label expenses", -expense.total(), expense))
        }
    }
}

@Composable
internal fun StatementView(
    statement: Statement,
    customControl: (@Composable (String, Boolean, () -> Unit) -> Unit)? = null,
    movementColor: (@Composable (StatementLine) -> Color)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Statement?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }

    fun save(uri: android.net.Uri?, pdf: Boolean) {
        val snapshot = pending
        pending = null
        if (uri == null) return
        if (snapshot == null) {
            status = "The statement changed. Choose Export again."
            failed = true
            return
        }
        exporting = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "w")).use { output ->
                        if (pdf) writePdf(snapshot, output, context) else writeCsv(snapshot, output)
                    }
                }
                status = if (pdf) "PDF saved" else "CSV saved"
                failed = false
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                status = "Could not save the statement."
                failed = true
            } finally {
                exporting = false
            }
        }
    }

    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { save(it, true) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { save(it, false) }
    Text(statement.title, style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val enabled = !exporting && pending == null
        val exportPdf = {
            pending = statement
            status = null
            pdf.launch("statement-${statement.period.start}.pdf")
        }
        val exportCsv = {
            pending = statement
            status = null
            csv.launch("statement-${statement.period.start}.csv")
        }
        if (customControl == null) {
            HomeControl("Export PDF", enabled = enabled, onClick = exportPdf)
            HomeControl("Export CSV", enabled = enabled, onClick = exportCsv)
        } else {
            customControl("Export PDF", enabled, exportPdf)
            customControl("Export CSV", enabled, exportCsv)
        }
    }
    status?.let {
        Text(it, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
    statement.opening?.let { Text("Opening balance PKR ${displayPkr(it)}") }
    if (statement.lines.isEmpty()) Text("No movements in this period.")
    statement.lines.forEach {
        if (movementColor == null) Text("${it.date} · ${it.type} · PKR ${displayPkr(it.amount)}")
        else {
            Text("${it.date} · ${it.type}")
            val amount = displayPkr(it.amount)
            Text("PKR ${if (it.amount.signum() > 0) "+" else ""}$amount", color = movementColor(it))
        }
        if (it.details.isNotBlank()) Text(it.details)
        if (it.note.isNotBlank()) Text(it.note)
        it.balance?.let { balance -> Text("Running balance PKR ${displayPkr(balance)}") }
        HorizontalDivider()
    }
    statement.closing?.let { Text("Closing balance PKR ${displayPkr(it)}") }
}
