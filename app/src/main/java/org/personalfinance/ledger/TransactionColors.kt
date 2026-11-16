package org.personalfinance.ledger

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

@Composable
internal fun transactionColor(kind: String): Color {
    val light = MaterialTheme.colorScheme.background.luminance() > .5f
    return when (kind) {
        "INCOME", "MAHAANA_GAIN" -> if (light) Color(0xFF006B4D) else Color(0xFF8AF1C0)
        "EXPENSE", "MAHAANA_LOSS" -> if (light) Color(0xFFA1203D) else Color(0xFFFF9CAF)
        "TRANSFER" -> if (light) Color(0xFF1459A3) else Color(0xFF90C8FF)
        "LEND", "BORROW", "MAKE_REPAYMENT", "RECEIVE_REPAYMENT" ->
            if (light) Color(0xFF6938A7) else Color(0xFFD4B4FF)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
