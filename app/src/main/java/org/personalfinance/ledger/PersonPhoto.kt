package org.personalfinance.ledger

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PersonPhoto(id: String, name: String, editable: Boolean = false, accent: Color? = null) {
    val context = LocalContext.current
    val file = remember(context, id) { pictureFile(context, "person-photos", id) }
    var bitmap by remember(id) { mutableStateOf<Bitmap?>(null) }
    var loaded by remember(id) { mutableStateOf(false) }
    LaunchedEffect(file) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching { file.openRead().use { BitmapFactory.decodeStream(it) } }.getOrNull()
        }
        loaded = true
    }
    if (editable) {
        EditablePersonPhoto(file, name, bitmap, loaded) { bitmap = it }
    } else {
        PersonThumbnail(bitmap, accent = accent)
    }
}

@Composable
private fun EditablePersonPhoto(
    file: android.util.AtomicFile, name: String, bitmap: Bitmap?, loaded: Boolean,
    onChange: (Bitmap?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var actions by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    onChange(withContext(Dispatchers.IO) { savePicture(context, uri, file) })
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    error = true
                } finally {
                    busy = false
                }
            }
        }
    }
    PersonThumbnail(bitmap, add = bitmap == null, modifier = Modifier
        .clickable(enabled = loaded && !busy, role = Role.Button) {
            error = false
            if (bitmap == null) picker.launch(arrayOf("image/*")) else actions = true
        }
        .semantics { contentDescription = if (bitmap == null) "Add photo for $name" else "Manage photo for $name" })
    if (error) Text("Could not load that photo.", color = MaterialTheme.colorScheme.error)
    if (actions) GlassDialog(onDismissRequest = { actions = false }) {
        Column(Modifier.fillMaxWidth().glass(opacity = .98f).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageHeader("Profile photo", onBack = { actions = false })
            HomeControl("Replace photo", Modifier.fillMaxWidth()) {
                actions = false
                picker.launch(arrayOf("image/*"))
            }
            HomeControl("Remove photo", Modifier.fillMaxWidth()) {
                actions = false
                busy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { file.delete() }
                        onChange(null)
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonThumbnail(bitmap: Bitmap?, modifier: Modifier = Modifier, add: Boolean = false, accent: Color? = null) {
    Box(Modifier.size(48.dp).glass(radius = 13).then(modifier), contentAlignment = Alignment.Center) {
        when {
            bitmap != null -> Image(bitmap.asImageBitmap(), null,
                Modifier.fillMaxSize().padding(3.dp).clip(RoundedCornerShape(10.dp)),
                contentScale = ContentScale.Crop)
            add -> Text("+", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            else -> CompositionLocalProvider(LocalContentColor provides (accent ?: MaterialTheme.colorScheme.onSurfaceVariant)) {
                FinanceIcon("Loans")
            }
        }
    }
}
