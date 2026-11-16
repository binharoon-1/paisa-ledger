package org.personalfinance.ledger

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.crypto.AEADBadTagException

@Composable
internal fun BackupScreen(repository: LedgerRepository, opened: Boolean, scroll: androidx.compose.foundation.ScrollState, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<BackupSnapshot?>(null) }
    var pending by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    fun runOperation(action: suspend () -> Unit) {
        busy = true
        status = null
        scope.launch {
            try {
                action()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: AEADBadTagException) {
                status = "The password is incorrect or the backup is damaged."
            } catch (failure: IllegalArgumentException) {
                status = failure.message ?: "The backup is invalid."
            } catch (_: Exception) {
                status = "The backup operation failed. Your current ledger is intact."
            } finally {
                busy = false
            }
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = pending
        pending = null
        if (uri != null && bytes != null) runOperation {
            withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openOutputStream(uri, "w")).use { it.write(bytes) }
            }
            status = "Encrypted backup saved."
        }
        if (uri != null && bytes == null) status = "Choose Create backup again."
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val secret = password
            if (secret.isEmpty()) status = "Enter the backup password and select the file again."
            else runOperation {
                val snapshot = withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { LedgerBackup.read(it, secret) }
                }
                repository.validateBackup(context, snapshot)
                preview = snapshot
                password = ""
                confirmation = ""
            }
        }
    }

    fun back() {
        if (busy || pending != null) return
        if (preview != null) preview = null else close()
    }
    BackHandler { back() }
    PageHeader("Backup and restore", onBack = ::back)
    Column(Modifier.fillMaxWidth().verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val snapshot = preview
        if (snapshot != null) {
            Text("Backup ready to restore")
            Text("${snapshot.accounts} accounts · ${snapshot.loans} loans · ${snapshot.entries} ledger entries")
            if (opened) Text("Restoring replaces the current ledger.")
            HomeControl(if (opened) "Replace ledger and restore" else "Restore ledger", Modifier.fillMaxWidth(),
                selected = true, enabled = !busy) {
                runOperation {
                    repository.restoreBackup(snapshot)
                    preview = null
                    status = "Ledger restored."
                }
            }
            HomeControl("Cancel restore", enabled = !busy) { preview = null }
        } else {
            GlassField("Backup password", password, enabled = !busy && pending == null,
                transformation = PasswordVisualTransformation()) { password = it }
            HomeControl("Select backup to restore", Modifier.fillMaxWidth(),
                enabled = password.isNotEmpty() && !busy && pending == null) {
                open.launch(arrayOf("*/*"))
            }
            if (opened) {
                Text("Keep the password somewhere safe. You’ll need it to restore this backup.")
                GlassField("Confirm password for new backup", confirmation, enabled = !busy && pending == null,
                    transformation = PasswordVisualTransformation()) { confirmation = it }
                HomeControl("Create encrypted backup", Modifier.fillMaxWidth(), selected = true,
                    enabled = password.length >= 8 && password == confirmation && !busy && pending == null) {
                    val secret = password
                    runOperation {
                        val current = repository.backupSnapshot()
                        pending = withContext(Dispatchers.IO) { LedgerBackup.encrypt(current, secret) }
                        password = ""
                        confirmation = ""
                        save.launch("personal-finance-${java.time.LocalDate.now()}.pfbackup")
                    }
                }
            }
        }
        if (busy) CircularProgressIndicator()
        status?.let { Text(it) }
    }
}
