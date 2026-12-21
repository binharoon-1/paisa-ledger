package org.personalfinance.ledger

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val releases = "https://github.com/binharoon-1/paisa-ledger/releases"
private val stableTag = Regex("v?([0-9]{1,6})[.]([0-9]{1,6})(?:[.]([0-9]{1,6}))?")

private fun versionNumber(value: String): Long {
    val parts = requireNotNull(stableTag.matchEntire(value)).groupValues.drop(1)
    return parts.fold(0L) { total, part -> total * 1_000_000L + (part.toLongOrNull() ?: 0L) }
}

private suspend fun latestTag(): String = withContext(Dispatchers.IO) {
    val connection = URL("https://api.github.com/repos/binharoon-1/paisa-ledger/releases/latest")
        .openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 7_000
        connection.readTimeout = 7_000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        require(connection.responseCode == 200)
        connection.inputStream.bufferedReader().use { reader ->
            val buffer = CharArray(262_144)
            var size = 0
            while (size < buffer.size) {
                val count = reader.read(buffer, size, buffer.size - size)
                if (count == -1) break
                size += count
            }
            require(size < buffer.size)
            JSONObject(String(buffer, 0, size)).getString("tag_name").also { require(stableTag.matches(it)) }
        }
    } finally {
        connection.disconnect()
    }
}

@Composable
internal fun ReleaseSettings() {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    SettingsPanel("App updates", "↻") {
        Text("Installed version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
        HomeControl(if (checking) "Checking…" else "Check for updates", Modifier.fillMaxWidth(), enabled = !checking) {
            checking = true
            status = null
            update = null
            scope.launch {
                try {
                    val tag = latestTag()
                    if (versionNumber(tag) > versionNumber(BuildConfig.VERSION_NAME.removeSuffix("-rehearsal"))) {
                        update = tag
                        status = "Update $tag is available."
                    } else status = "You’re up to date."
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    status = "Could not check for updates. Try again or open GitHub Releases."
                } finally { checking = false }
            }
        }
        status?.let { Text(it) }
        val tag = update
        HomeControl(if (tag == null) "GitHub Releases ↗" else "Open update $tag ↗", Modifier.fillMaxWidth()) {
            uri.openUri(if (tag == null) releases else "$releases/tag/$tag")
        }
        if (BuildConfig.SIGNUP_URL.isNotBlank()) {
            HomeControl("Sign up for release emails ↗", Modifier.fillMaxWidth()) {
                uri.openUri(BuildConfig.SIGNUP_URL)
            }
            Text("Optional. The signup form collects your email for release news. Your finance data stays on this device.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
