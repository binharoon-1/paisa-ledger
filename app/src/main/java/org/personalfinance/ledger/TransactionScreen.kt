package org.personalfinance.ledger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun TransactionScreen(repository: LedgerRepository, openingDate: String, startKind: TransactionKind? = null,
    onClose: (() -> Unit)? = null,
    historyRows: kotlinx.coroutines.flow.StateFlow<List<HistoryRow>?>? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState()
) {
    val scope = rememberCoroutineScope()
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var detail by remember { mutableStateOf<HistoryRow?>(null) }
    var voidId by remember { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(startKind != null) }
    var filter by rememberSaveable { mutableStateOf("") }
    var typeFilter by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(startKind ?: TransactionKind.EXPENSE) }
    var date by rememberSaveable {
        mutableStateOf(maxOf(LocalDate.now().toString(), openingDate))
    }
    var account by rememberSaveable { mutableStateOf("") }
    var other by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var newCategory by rememberSaveable { mutableStateOf(false) }
    var categoryName by rememberSaveable { mutableStateOf("") }
    var personName by rememberSaveable { mutableStateOf("") }
    var token by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    androidx.activity.compose.BackHandler(enabled = adding) {
        if (!saving) { error = null; if (onClose != null) onClose() else adding = false }
    }
    if (!adding) {
        detail?.let { transaction ->
            TransactionDetails(transaction) { detail = null }
        }
        voidId?.let { id ->
            GlassDialog(onDismissRequest = { if (!saving) voidId = null }) {
                Column(Modifier.fillMaxWidth().glass(opacity = .98f).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Void this transaction?", style = MaterialTheme.typography.titleLarge)
                    Text("Its movements will be removed from the ledger balances.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HomeControl("Cancel", enabled = !saving) { voidId = null }
                        HomeControl("Void transaction", selected = true, enabled = !saving) {
                            saving = true
                            scope.launch {
                                try {
                                    repository.voidTransaction(id)
                                    voidId = null
                                } catch (failure: CancellationException) {
                                    throw failure
                                } catch (failure: IllegalArgumentException) {
                                    error = failure.message
                                    voidId = null
                                } catch (_: Exception) {
                                    error = "Could not void the transaction."
                                    voidId = null
                                } finally { saving = false }
                            }
                        }
                    }
                }
            }
        }
        val loaded = historyRows?.collectAsStateWithLifecycle()?.value
        val history = loaded.orEmpty()
        val matching = remember(history, filter, typeFilter) {
            val query = filter.trim()
            if (query.isEmpty() && typeFilter.isEmpty()) return@remember history
            history.filter {
                if (typeFilter.isNotEmpty() && it.kind != typeFilter) return@filter false
                query.isEmpty() || listOfNotNull(it.date, TransactionKind.valueOf(it.kind).label, it.account, it.note,
                        it.person, it.category, it.destination, displayPkr(it.amount), formatPkr(it.amount))
                        .any { field -> field.contains(query, ignoreCase = true) }
            }
        }
        val grouped = remember(matching) { matching.groupBy { it.date } }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    TransactionSearch(filter) { filter = it; listState.requestScrollToItem(0) }
                    Choice("All types", typeFilter, listOf("" to "All types") +
                        TransactionKind.entries.map { it.name to it.label }) { typeFilter = it; listState.requestScrollToItem(0) }
                }
            }
            if (loaded != null && matching.isEmpty()) item { Text(if (history.isEmpty()) "No transactions yet" else "No matching transactions") }
            grouped.forEach { (day, transactions) ->
                item(key = "date-$day") {
                    Row(Modifier.padding(top = 10.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(LocalDate.parse(day).format(java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM yyyy")),
                            color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold)
                        HorizontalDivider(Modifier.weight(1f))
                    }
                }
                items(transactions, key = { it.id }) { transaction ->
                    TransactionTile(transaction, onOpen = { detail = transaction }, onEdit = {
                        scope.launch {
                            try {
                                val draft = repository.loadTransaction(transaction.id)
                                editingId = transaction.id
                                token = draft.token
                                date = draft.date
                                kind = draft.kind
                                account = draft.account
                                other = draft.other
                                amount = draft.amount
                                note = draft.note
                                error = null
                                adding = true
                            } catch (failure: CancellationException) {
                                throw failure
                            } catch (_: Exception) {
                                error = "Could not load the transaction."
                            }
                        }
                    }, onVoid = { voidId = transaction.id })
                }
            }
        }
        return
    }

    val accounts by repository.activeAccounts.collectAsStateWithLifecycle(emptyList())
    val categories by repository.activeCategories.collectAsStateWithLifecycle(emptyList())
    val allPeople by repository.allPeople.collectAsStateWithLifecycle(emptyList())
    val people = remember(allPeople) { allPeople.filterNot { it.archived } }

    if (newCategory) GlassDialog(onDismissRequest = { if (!saving) newCategory = false }) {
        Column(Modifier.fillMaxWidth().glass(opacity = .98f).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PageHeader("New category", onBack = { if (!saving) newCategory = false })
            GlassField("Category name", categoryName, enabled = !saving) { categoryName = it }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            HomeControl("Add category", Modifier.fillMaxWidth(), selected = true,
                enabled = !saving && categoryName.isNotBlank()) {
                saving = true
                error = null
                scope.launch {
                    try {
                        other = repository.addLookup(LookupGroup.CATEGORY, categoryName, kind.name)
                        newCategory = false
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        error = "Could not add the category."
                    } finally { saving = false }
                }
            }
        }
    }
    val needsCategory = kind == TransactionKind.INCOME || kind == TransactionKind.EXPENSE
    val direction = kind.repaymentDirection
    val day = date.trim()
    val validDate = remember(day, openingDate) {
        runCatching { LocalDate.parse(day).year in 1..9999 && day >= openingDate }.getOrDefault(false)
    }
    val repaymentChoices = if (direction != null && validDate) {
        val movements by repository.loanMovements.collectAsStateWithLifecycle(emptyList())
        remember(movements, direction, day, editingId) {
            repaymentOptions(movements, direction, day, editingId)
        }
    } else emptyMap()
    val limit = repaymentChoices[other]?.available()
    val parsed = runCatching { parsePaisa(amount) }.getOrNull()
    val tooMuch = limit != null && parsed != null && parsed.toBigInteger() > limit
    LaunchedEffect(amount, other, date, account, kind, note) { error = null }
    val canSave = !saving && validDate && accounts.any { it.id == account } &&
        (direction == null || (limit != null && !tooMuch)) &&
        (kind in setOf(TransactionKind.MAHAANA_GAIN, TransactionKind.MAHAANA_LOSS) || other.isNotBlank()) &&
        parsed != null && parsed > 0L
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassField("Amount", amount, transformation = moneyGrouping, currencyAccent = transactionColor(kind.name)) {
            amount = it
        }
        Choice("Type", kind.name, TransactionKind.entries.map { it.name to it.label }) {
            if (it == kind.name) return@Choice
            kind = TransactionKind.valueOf(it)
            other = ""
            if (kind == TransactionKind.MAHAANA_GAIN || kind == TransactionKind.MAHAANA_LOSS) {
                account = accounts.firstOrNull { it.type == "SAVINGS" }?.id.orEmpty()
            }
        }
        OpeningField("Date (YYYY-MM-DD)", date) { date = it }
        if (!validDate) Text("Use YYYY-MM-DD on or after $openingDate.", color = MaterialTheme.colorScheme.error)
        if (amount.isNotBlank() && (parsed == null || parsed <= 0L))
            Text("Enter a positive amount with up to two decimal places.", color = MaterialTheme.colorScheme.error)
        Choice(if (kind == TransactionKind.TRANSFER) "From account" else "Account", account,
            accounts.filter { kind != TransactionKind.MAHAANA_GAIN && kind != TransactionKind.MAHAANA_LOSS || it.type == "SAVINGS" }
                .map { it.id to it.name }) {
            account = it
            if (kind == TransactionKind.TRANSFER && other == it) other = ""
        }
        when (kind) {
            TransactionKind.INCOME, TransactionKind.EXPENSE -> {
                val options = categories.filter { it.kind == kind.name }.map { it.id to it.name }
                Choice("Category", other, options) { other = it }
            }
            TransactionKind.TRANSFER ->
                Choice("To account", other, accounts.filter { it.id != account }.map { it.id to it.name }) { other = it }
            TransactionKind.LEND, TransactionKind.BORROW -> {
                Choice("Person", other, people.map { it.id to it.name }) { other = it }
                OpeningField("New person's name", personName) { personName = it }
                HomeControl("Add person", enabled = !saving && personName.isNotBlank()) {
                    val name = personName.trim()
                    val originalKind = kind
                    saving = true
                    scope.launch {
                        try {
                            val id = people.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
                                ?: repository.addLookup(LookupGroup.PERSON, name, "")
                            if (kind == originalKind) other = id
                            personName = ""
                        } catch (failure: CancellationException) {
                            throw failure
                        } catch (_: Exception) {
                            error = "Could not add the person. Try again."
                        } finally { saving = false }
                    }
                }
            }
            TransactionKind.RECEIVE_REPAYMENT, TransactionKind.MAKE_REPAYMENT -> {
                val eligible = allPeople.filter { it.id in repaymentChoices }
                Choice("Person", other, eligible.map { it.id to it.name }) { other = it }
                if (validDate) {
                    val message = when {
                        eligible.isEmpty() -> "Nothing available to repay on $day after existing repayments."
                        limit == null -> "Choose a person with an outstanding balance on this date."
                        tooMuch -> "Maximum on $day: PKR ${displayPkr(limit)} after existing repayments."
                        else -> "Available on $day: PKR ${displayPkr(limit)}"
                    }
                    Text(message, style = MaterialTheme.typography.bodyMedium,
                        color = if (tooMuch) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    if (repaymentChoices[other].orEmpty().size > 1)
                        Text("Applied to the oldest eligible loans first.", style = MaterialTheme.typography.bodySmall)
                }
            }
            TransactionKind.MAHAANA_GAIN, TransactionKind.MAHAANA_LOSS -> Unit
        }
        if (needsCategory) HomeControl("+  Add category", enabled = !saving) {
            categoryName = ""
            error = null
            newCategory = true
        }
        OpeningField("Description (optional)", note) { note = it }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeControl(if (saving) "Saving…" else "Save transaction", Modifier.fillMaxWidth(),
                selected = true, enabled = canSave) {
                val request = TransactionRequest(token, date.trim(), kind, account, other, amount, note, editingId)
                saving = true
                error = null
                scope.launch {
                    try {
                        repository.saveTransaction(request)
                        token = UUID.randomUUID().toString()
                        amount = ""
                        note = ""
                        if (onClose != null) onClose() else adding = false
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (failure: IllegalArgumentException) {
                        error = failure.message
                    } catch (_: ArithmeticException) {
                        error = "Amount is out of range."
                    } catch (_: Exception) {
                        error = "Could not save the transaction. Try again."
                    } finally {
                        saving = false
                    }
                }
            }
            if (onClose == null) UtilityButton(UtilityIcon.BACK, label = "Cancel editing", enabled = !saving) {
                error = null
                adding = false
            }
        }
    }
}

@Composable
internal fun Choice(label: String, selected: String, options: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val value = options.firstOrNull { it.first == selected }?.second
    Row(Modifier.fillMaxWidth().glass(radius = 16).clickable(role = Role.Button) { expanded = true }
        .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Text(value ?: if (options.isEmpty()) "No options available" else "Choose ${label.lowercase()}",
                color = if (value == null) colors.onSurfaceVariant else colors.onSurface,
                style = MaterialTheme.typography.bodyLarge)
        }
        Text("›", color = colors.primary, style = MaterialTheme.typography.titleLarge)
    }
    if (expanded) GlassDialog(onDismissRequest = { expanded = false }) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 520.dp).glass(opacity = .98f)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            UtilityButton(UtilityIcon.BACK) { expanded = false }
            ScreenHeading(label)
            if (options.isEmpty()) Text("No options available")
            options.forEach { (id, name) ->
                HomeControl(name, Modifier.fillMaxWidth(), selected = id == selected) {
                    onSelect(id)
                    expanded = false
                }
            }
        }
    }
}

@Composable
private fun TransactionTile(transaction: HistoryRow, onOpen: () -> Unit, onEdit: () -> Unit, onVoid: () -> Unit) {
    val color = transactionColor(transaction.kind)
    Column(Modifier.fillMaxWidth().glass().clickable(role = Role.Button, onClick = onOpen).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(TransactionKind.valueOf(transaction.kind).label, Modifier.weight(1f),
                color = color, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(activityAmount(transaction), color = color, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f).padding(bottom = 3.dp)) {
                Text(transaction.destination?.let { "${transaction.account} → $it" }
                    ?: listOfNotNull(transaction.account, transaction.person ?: transaction.category).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall)
                if (transaction.note.isNotBlank()) {
                    Text(transaction.note, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        style = MaterialTheme.typography.labelSmall,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            UtilityButton(UtilityIcon.EDIT, compact = true, onClick = onEdit)
            UtilityButton(UtilityIcon.VOID, compact = true, onClick = onVoid)
        }
    }
}

@Composable
private fun TransactionDetails(transaction: HistoryRow, close: () -> Unit) {
    GlassDialog(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().heightIn(max = 580.dp).glass(opacity = .98f)
            .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PageHeader("Transaction", onBack = close)
            val color = transactionColor(transaction.kind)
            Text(TransactionKind.valueOf(transaction.kind).label, color = color,
                style = MaterialTheme.typography.titleLarge)
            Text(activityAmount(transaction), color = color, style = MaterialTheme.typography.headlineMedium)
            DetailField("Date", transaction.date)
            DetailField(if (transaction.destination == null) "Account" else "From account", transaction.account)
            transaction.destination?.let { DetailField("To account", it) }
            transaction.category?.let { DetailField("Category", it) }
            transaction.person?.let { DetailField("Person", it) }
            DetailField("Description", transaction.note.ifBlank { "No description" })
        }
    }
}

@Composable
private fun DetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium)
        Text(value)
    }
}

private fun activityAmount(transaction: HistoryRow): String =
    "PKR ${if (transaction.amount > 0) "+" else ""}${displayPkr(transaction.amount)}"


@Composable
private fun TransactionSearch(value: String, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.foundation.text.BasicTextField(
        value = value, onValueChange = onChange, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.primary),
        decorationBox = { field ->
            Row(Modifier.fillMaxWidth().glass(radius = 40, opacity = .92f)
                .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                UtilityGlyph(UtilityIcon.SEARCH, colors.onSurfaceVariant, Modifier.size(20.dp))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text("Search transactions", color = colors.onSurfaceVariant)
                    field()
                }
                if (value.isNotEmpty()) UtilityButton(UtilityIcon.CLEAR, compact = true, label = "Clear search") {
                    onChange("")
                }
            }
        }
    )
}
