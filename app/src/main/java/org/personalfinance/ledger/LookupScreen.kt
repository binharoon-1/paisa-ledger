package org.personalfinance.ledger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

enum class LookupGroup(val label: String, val types: List<String>) {
    ACCOUNT("Accounts", listOf("CASH", "BANK", "WALLET", "SAVINGS")),
    CATEGORY("Categories", listOf("EXPENSE", "INCOME")),
    PERSON("People", emptyList())
}

private data class LookupRow(val id: String, val name: String, val archived: Boolean, val type: String = "")

@Composable
internal fun LookupScreen(repository: LedgerRepository, group: LookupGroup, showHeading: Boolean = true) {
    val accounts by repository.allAccounts.collectAsStateWithLifecycle(emptyList())
    val categories by repository.allCategories.collectAsStateWithLifecycle(emptyList())
    val people by repository.allPeople.collectAsStateWithLifecycle(emptyList())
    val rows = when (group) {
        LookupGroup.ACCOUNT -> accounts.map { LookupRow(it.id, it.name, it.archived, it.type) }
        LookupGroup.CATEGORY -> categories.map { LookupRow(it.id, it.name, it.archived, it.kind) }
        LookupGroup.PERSON -> people.map { LookupRow(it.id, it.name, it.archived) }
    }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<LookupRow?>(null) }
    var name by remember { mutableStateOf("") }
    var openingBalance by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun submit(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
                editing = null
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: IllegalArgumentException) {
                error = failure.message
            } catch (_: Exception) {
                error = "Could not save the change."
            } finally {
                busy = false
            }
        }
    }

    if (showHeading) Text(group.label, style = MaterialTheme.typography.titleLarge)
    val selected = editing
    androidx.activity.compose.BackHandler(enabled = selected != null) {
        if (!busy) { editing = null; error = null }
    }
    val account = group == LookupGroup.ACCOUNT
    val category = group == LookupGroup.CATEGORY
    val noun = when (group) {
        LookupGroup.ACCOUNT -> "account"
        LookupGroup.CATEGORY -> "category"
        LookupGroup.PERSON -> "person"
    }
    var categoryKind by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("EXPENSE") }
    if (selected == null) {
        if (category) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            group.types.forEach { kind ->
                HomeControl(kind.lowercase().replaceFirstChar(Char::uppercase), Modifier.weight(1f),
                    selected = kind == categoryKind) { categoryKind = kind }
            }
        }
        HomeControl("+  Add $noun", Modifier.fillMaxWidth(), selected = true) {
            name = ""
            openingBalance = ""
            type = if (category) categoryKind else group.types.firstOrNull().orEmpty()
            editing = LookupRow("", "", false)
        }
        val visibleRows = if (category) rows.filter { it.type == categoryKind } else rows
        if (category && visibleRows.isEmpty()) Text("No categories in this group.")
        visibleRows.forEach { row ->
            Row(Modifier.fillMaxWidth().glass(radius = 20).clickable {
                name = row.name
                type = row.type
                editing = row
            }.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when (group) {
                    LookupGroup.ACCOUNT -> FinanceIcon("Accounts")
                    LookupGroup.PERSON -> PersonPhoto(row.id, row.name)
                    LookupGroup.CATEGORY -> Box(Modifier.size(38.dp).glass(radius = 12),
                        contentAlignment = Alignment.Center) {
                        Text(if (row.type == "INCOME") "↙" else "↗", color = transactionColor(row.type))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(row.name, style = MaterialTheme.typography.titleMedium)
                    val status = if (row.archived) " · Archived" else ""
                    if (account || row.archived) Text(
                        if (account) row.type.lowercase().replaceFirstChar(Char::uppercase) + status else "Archived",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium)
                }
                Text("›", color = MaterialTheme.colorScheme.primary)
            }
        }
    } else {
        Column(Modifier.fillMaxWidth().glass().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (selected.id.isEmpty()) "New $noun" else "Edit $noun",
                style = MaterialTheme.typography.titleLarge)
            if (group == LookupGroup.PERSON && selected.id.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PersonPhoto(selected.id, selected.name, editable = true)
                    Text("Profile photo", style = MaterialTheme.typography.labelLarge)
                }
            }
            OpeningField("${noun.replaceFirstChar(Char::uppercase)} name", name) { name = it }
            if (group.types.isNotEmpty() && selected.id.isEmpty()) {
                Text("${noun.replaceFirstChar(Char::uppercase)} type", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.types.forEach { option ->
                        HomeControl(option.lowercase().replaceFirstChar(Char::uppercase),
                            selected = type == option, enabled = !busy) { type = option }
                    }
                }
            }
            if (account && selected.id.isEmpty()) {
                OpeningField("Opening balance in PKR", openingBalance, money = true) { openingBalance = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UtilityButton(UtilityIcon.BACK, enabled = !busy) { editing = null; error = null }
                HomeControl("Save $noun", Modifier.weight(1f), selected = true,
                    enabled = !busy && name.isNotBlank()) {
                    val enteredName = name
                    val enteredType = type
                    val enteredBalance = openingBalance
                    submit {
                        if (selected.id.isEmpty()) repository.addLookup(group, enteredName, enteredType, enteredBalance)
                        else repository.updateLookup(group, selected.id, enteredName, selected.archived)
                    }
                }
            }
        }
        if (selected.id.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeControl(if (selected.archived) "Unarchive" else "Archive", enabled = !busy) {
                    submit { repository.updateLookup(group, selected.id, selected.name, !selected.archived) }
                }
                HomeControl("Delete unused", enabled = !busy) {
                    submit { repository.deleteLookup(group, selected.id) }
                }
            }
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
