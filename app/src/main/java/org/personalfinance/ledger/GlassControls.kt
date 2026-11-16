package org.personalfinance.ledger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
internal fun GlassDialog(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismissRequest) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Box(Modifier.revealPage(Unit, dialog = true)) { content() }
        }
    }
}

@Composable
internal fun GlassField(
    label: String, value: String, enabled: Boolean = true,
    transformation: VisualTransformation = VisualTransformation.None,
    currencyAccent: androidx.compose.ui.graphics.Color? = null, onChange: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
        visualTransformation = transformation,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = (if (currencyAccent == null) MaterialTheme.typography.bodyLarge
            else MaterialTheme.typography.headlineMedium).copy(color = currencyAccent ?: colors.onSurface),
        keyboardOptions = if (currencyAccent == null) androidx.compose.foundation.text.KeyboardOptions.Default
            else androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
        cursorBrush = SolidColor(colors.primary),
        decorationBox = { field ->
            Column(Modifier.fillMaxWidth().glass(radius = 16).heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                if (currencyAccent == null) field()
                else Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("PKR", color = currencyAccent, style = MaterialTheme.typography.labelLarge)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) Text("0.00", color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.headlineMedium)
                        field()
                    }
                }
            }
        }
    )
}
