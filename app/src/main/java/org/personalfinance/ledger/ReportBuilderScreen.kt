package org.personalfinance.ledger

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate

private enum class Criterion(val label: String) {
    ACCOUNT("Account"), CATEGORY("Category"), TYPE("Type"), DESCRIPTION("Description")
}

private fun reportType(kind: String): String = when (kind) {
    "LEND", "BORROW", "RECEIVE_REPAYMENT", "MAKE_REPAYMENT" -> "LOANS"
    "MAHAANA_GAIN", "MAHAANA_LOSS" -> "VALUATION"
    else -> kind
}

@Composable
internal fun ReportBuilderScreen(
    repository: LedgerRepository, settings: LedgerSettings, scroll: androidx.compose.foundation.ScrollState, onBack: () -> Unit
) {
    val rows by repository.reportPostings.collectAsStateWithLifecycle(null)
    val accounts by repository.allAccounts.collectAsStateWithLifecycle(emptyList())
    val categories by repository.allCategories.collectAsStateWithLifecycle(emptyList())
    val cutover = LocalDate.parse(settings.date)
    val anchor = maxOf(LocalDate.now(), cutover)
    var from by rememberSaveable { mutableStateOf(maxOf(anchor.withDayOfMonth(1), cutover).toString()) }
    var through by rememberSaveable { mutableStateOf(anchor.toString()) }
    var picker by rememberSaveable { mutableStateOf<Criterion?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(false) }
    var accountIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var categoryIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var types by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var descriptions by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var preview by remember { mutableStateOf<Statement?>(null) }
    var error by remember { mutableStateOf(false) }
    fun selected(criterion: Criterion) = when (criterion) {
        Criterion.ACCOUNT -> accountIds
        Criterion.CATEGORY -> categoryIds
        Criterion.TYPE -> types
        Criterion.DESCRIPTION -> descriptions
    }
    fun select(criterion: Criterion, ids: List<String>) {
        when (criterion) {
            Criterion.ACCOUNT -> accountIds = ArrayList(ids)
            Criterion.CATEGORY -> categoryIds = ArrayList(ids)
            Criterion.TYPE -> types = ArrayList(ids)
            Criterion.DESCRIPTION -> descriptions = ArrayList(ids)
        }
    }
    fun back() {
        when {
            picker != null -> picker = null
            preview != null -> preview = null
            else -> onBack()
        }
    }
    BackHandler { back() }
    LaunchedEffect(picker, preview) { scroll.scrollTo(0) }
    val criterion = picker
    val statement = preview
    PageHeader(criterion?.label ?: if (statement != null) "Report preview" else "Generate report", onBack = ::back)
    Column(Modifier.fillMaxWidth().revealPage(criterion ?: if (statement != null) "Preview" else "Criteria").verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            criterion != null -> {
                val options = when (criterion) {
                    Criterion.ACCOUNT -> accounts.map { it.id to it.name }
                    Criterion.CATEGORY -> categories.map { it.id to "${it.name} · ${it.kind.lowercase()}" } + ("" to "Uncategorized")
                    Criterion.TYPE -> listOf("INCOME" to "Income", "EXPENSE" to "Expense",
                        "TRANSFER" to "Transfer", "LOANS" to "Lendings & Borrowings",
                        "VALUATION" to "Savings valuation")
                    Criterion.DESCRIPTION -> rows.orEmpty().asSequence().filter { it.kind != "OPENING" }
                        .map { it.note }.distinct().sorted().map { it to it.ifBlank { "No description" } }.toList()
                }
                val ids = selected(criterion)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UtilityButton(UtilityIcon.SEARCH, selected = search, label = if (search) "Hide search" else "Search") { search = !search; query = "" }
                    UtilityButton(UtilityIcon.SELECT_ALL) { select(criterion, options.map { it.first }) }
                    UtilityButton(UtilityIcon.CLEAR) { select(criterion, emptyList()) }
                    UtilityButton(UtilityIcon.DONE, selected = true) { picker = null }
                }
                if (search) GlassField("Search options", query) { query = it }
                val matches = options.filter { it.second.contains(query.trim(), ignoreCase = true) }
                if (matches.isEmpty()) Text("No matching options")
                matches.forEach { (id, label) ->
                    val checked = id in ids
                    HomeControl(if (checked) "✓  $label" else label, Modifier.fillMaxWidth(), selected = checked) {
                        select(criterion, if (checked) ids - id else ids + id)
                    }
                }
            }
            statement != null -> {
                Text(statement.period.label)
                Text(statement.coverage)
                StatementView(statement,
                    customControl = { label, enabled, action -> HomeControl(label, enabled = enabled, onClick = action) },
                    movementColor = { transactionColor(it.kind) })
            }
            else -> {
                Criterion.entries.forEach { item ->
                    val count = selected(item).size
                    HomeControl("${item.label}  ·  ${if (count == 0) "Any" else "$count selected"}  ›", Modifier.fillMaxWidth()) {
                        query = ""
                        search = false
                        picker = item
                    }
                }
                Text("Custom date range", style = MaterialTheme.typography.titleMedium)
                HomeDateField("From", from) { from = it; error = false }
                HomeDateField("Through", through) { through = it; error = false }
                if (error) Text("Enter a valid date range in YYYY-MM-DD format.", color = MaterialTheme.colorScheme.error)
                HomeControl("Build report", Modifier.fillMaxWidth(), selected = true, enabled = rows != null) {
                    val period = runCatching {
                        val start = LocalDate.parse(from.trim())
                        val end = LocalDate.parse(through.trim())
                        require(start.year in 1..9998 && end.year in 1..9998)
                        ReportPeriod(start, end.plusDays(1))
                    }.getOrNull()
                    error = period == null
                    if (period != null) {
                        val singleAccount = accounts.firstOrNull {
                            it.id == accountIds.singleOrNull() && categoryIds.isEmpty() &&
                                types.isEmpty() && descriptions.isEmpty()
                        }
                        val matches = rows.orEmpty().groupBy { it.id }.values.filter { entry ->
                            val row = entry.first()
                            (accountIds.isEmpty() || entry.any { it.bucketKind == "ACCOUNT" && it.bucketId in accountIds }) &&
                                (categoryIds.isEmpty() || (row.categoryId ?: "") in categoryIds) &&
                                (types.isEmpty() || reportType(row.kind) in types) &&
                                (descriptions.isEmpty() || row.note in descriptions)
                        }.flatten()
                        preview = if (singleAccount != null) {
                            buildStatement(rows.orEmpty(), period, settings,
                                StatementTarget(singleAccount.id, singleAccount.name, "ACCOUNT"))
                        } else {
                            buildStatement(matches, period, settings).copy(title = "Filtered transaction report")
                        }
                    }
                }
            }
        }
    }
}
