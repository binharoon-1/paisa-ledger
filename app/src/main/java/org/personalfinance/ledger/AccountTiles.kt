package org.personalfinance.ledger

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.get
import android.graphics.BitmapFactory
import android.graphics.Color as Pixel
import android.net.Uri
import android.util.AtomicFile
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class AccountLogo(val bitmap: Bitmap, val tint: Color)

@Composable
internal fun AccountTiles(accounts: List<AccountBalance>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ids = accounts.map { it.id }
    var logos by remember { mutableStateOf<Map<String, AccountLogo>>(emptyMap()) }
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(ids) {
        logos = withContext(Dispatchers.IO) {
            ids.mapNotNull { id -> readLogo(context, id)?.let { id to it } }.toMap()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = pendingId
        pendingId = null
        if (uri != null && id != null) {
            busy = true
            error = null
            scope.launch {
                try {
                    val logo = withContext(Dispatchers.IO) { saveLogo(context, id, uri) }
                    logos = logos + (id to logo)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    error = "Could not load that PNG. Choose a different image."
                } finally {
                    busy = false
                }
            }
        }
    }
    fun choose(id: String) {
        pendingId = id
        picker.launch(arrayOf("image/png"))
    }
    val editing = accounts.firstOrNull { it.id == editingId }
    if (editing != null) GlassDialog(onDismissRequest = { editingId = null }) {
        Column(Modifier.fillMaxWidth().glass(opacity = .98f).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageHeader(editing.name, onBack = { editingId = null })
            HomeControl("Replace logo", Modifier.fillMaxWidth()) {
                editingId = null
                choose(editing.id)
            }
            HomeControl("Remove logo", Modifier.fillMaxWidth()) {
                editingId = null
                busy = true
                error = null
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { logoFile(context, editing.id).delete() }
                        logos = logos - editing.id
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        error = "Could not remove the logo."
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    accounts.forEach { account ->
        val logo = logos[account.id]
        AccountTile(account, logo, !busy && pendingId == null) {
            if (logo == null) choose(account.id) else editingId = account.id
        }
    }
}

@Composable
private fun AccountTile(account: AccountBalance, logo: AccountLogo?, enabled: Boolean, onLogo: () -> Unit) {
    BalanceTile(account.name, account.amount.toBigInteger(), logo?.tint) {
        Box(
            Modifier.size(48.dp).glass(radius = 13)
                .clickable(enabled = enabled, role = Role.Button, onClick = onLogo)
                .semantics { contentDescription = if (logo == null) "Add logo for ${account.name}" else "Manage logo for ${account.name}" },
            contentAlignment = Alignment.Center
        ) {
            if (logo == null) Text("+", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            else Image(logo.bitmap.asImageBitmap(), null, Modifier.fillMaxSize().padding(4.dp)
                .clip(RoundedCornerShape(9.dp)), contentScale = ContentScale.Fit)
        }
    }
}

internal data class LoanSummary(
    val personId: String, val name: String, val net: java.math.BigInteger, val outstanding: Boolean
) {
    val label get() = when {
        net.signum() > 0 -> "Net owed to you"
        net.signum() < 0 -> "Net you owe"
        outstanding -> "Equal balances"
        else -> "Settled"
    }
}

internal fun loanSummaries(loans: List<LoanBalance>) = loans.groupBy { it.personId }.map { (id, rows) ->
    LoanSummary(id, rows.first().name, rows.sumOf { it.amount.toBigInteger() }, rows.any { it.amount != 0L })
}

@Composable
internal fun LoanTile(summary: LoanSummary) {
    val tint = when (summary.net.signum()) {
        1 -> transactionColor("INCOME")
        -1 -> transactionColor("EXPENSE")
        else -> null
    }
    BalanceTile(summary.name, summary.net.abs(), tint, subtitle = summary.label, colorAmount = true) {
        PersonPhoto(summary.personId, summary.name, accent = tint)
    }
}

@Composable
private fun BalanceTile(
    name: String, amount: java.math.BigInteger, tint: Color?, subtitle: String? = null,
    colorAmount: Boolean = false, leading: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().glass(radius = 20)
            .then(if (tint == null) Modifier else Modifier
                .background(Brush.horizontalGradient(listOf(tint.copy(alpha = .29f), tint.copy(alpha = .08f))))
                .border(1.dp, tint.copy(alpha = .48f), shape))
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(name, color = colors.onSurface, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall)
        }
        Text("PKR ${displayPkr(amount)}", color = if (colorAmount) tint ?: colors.onSurface else colors.onSurface,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}


private fun logoFile(context: Context, id: String): AtomicFile = pictureFile(context, "account-logos", id)

internal fun pictureFile(context: Context, folder: String, id: String): AtomicFile {
    val key = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
    return AtomicFile(File(context.filesDir, "$folder/$key.png"))
}

private fun readLogo(context: Context, id: String): AccountLogo? = runCatching {
    logoFile(context, id).openRead().use { file ->
        BitmapFactory.decodeStream(file)?.let { AccountLogo(it, imageTint(it)) }
    }
}.getOrNull()

private fun saveLogo(context: Context, id: String, uri: Uri): AccountLogo {
    val bitmap = savePicture(context, uri, logoFile(context, id), pngOnly = true)
    return AccountLogo(bitmap, imageTint(bitmap))
}

internal fun savePicture(context: Context, uri: Uri, file: AtomicFile, pngOnly: Boolean = false): Bitmap {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    requireNotNull(resolver.openInputStream(uri)).use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outMimeType?.startsWith("image/") == true && bounds.outWidth > 0 && bounds.outHeight > 0)
    require(!pngOnly || bounds.outMimeType == "image/png")
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 512) inSampleSize *= 2
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bitmap = requireNotNull(resolver.openInputStream(uri)).use {
        requireNotNull(BitmapFactory.decodeStream(it, null, options))
    }
    val output = file.startWrite()
    try {
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        file.finishWrite(output)
    } catch (failure: Throwable) {
        file.failWrite(output)
        throw failure
    }
    return bitmap
}

private fun imageTint(bitmap: Bitmap): Color {
    val weights = FloatArray(24)
    val red = FloatArray(24)
    val green = FloatArray(24)
    val blue = FloatArray(24)
    val hsv = FloatArray(3)
    val stride = (maxOf(bitmap.width, bitmap.height) / 40).coerceAtLeast(1)
    for (y in 0 until bitmap.height step stride) for (x in 0 until bitmap.width step stride) {
        val pixel = bitmap[x, y]
        val alpha = Pixel.alpha(pixel) / 255f
        if (alpha < .1f) continue
        Pixel.colorToHSV(pixel, hsv)
        val bin = if (hsv[1] < .18f) 23 else (hsv[0] / 16f).toInt().coerceIn(0, 22)
        val weight = alpha * (if (bin == 23) .08f else hsv[1] * (.45f + .55f * hsv[2]))
        weights[bin] += weight
        red[bin] += Pixel.red(pixel) * weight
        green[bin] += Pixel.green(pixel) * weight
        blue[bin] += Pixel.blue(pixel) * weight
    }
    val bin = weights.indices.maxBy { weights[it] }
    val weight = weights[bin]
    return if (weight == 0f) Color(0xFF8095A7) else Color(
        (red[bin] / weight / 255f).coerceIn(0f, 1f),
        (green[bin] / weight / 255f).coerceIn(0f, 1f),
        (blue[bin] / weight / 255f).coerceIn(0f, 1f)
    )
}
