package org.personalfinance.ledger

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal enum class StartupGuide { TOUR, TIP }
internal data class GuideCard(val title: String, val detail: String, val icon: String)

private val tourCards = listOf(
    GuideCard("Welcome to Paisa Ledger", "Start with an empty ledger, add opening balances, or restore an encrypted backup during setup.", "Home"),
    GuideCard("Set up your accounts", "Open Accounts and tap + to add the places you keep money. Add income and expense categories in Settings.", "Accounts"),
    GuideCard("Record your first transaction", "Tap + on Overview or Transactions, choose a type, and enter the amount, date, and account. Tap a transaction to see its details.", "Transactions"),
    GuideCard("Track money owed", "Use Lendings & Borrowings in the + menu to record a loan or repayment. The Loans tab shows the net amount per person.", "Loans"),
    GuideCard("Review and protect your data", "Change the cash-flow period on Overview, or tap Generate report to make a PDF or CSV. Create an encrypted backup in Settings.", "Reports")
)

internal val startupTips = listOf(
    GuideCard("Zoom in on cash flow", "Tap the period beside Cash flow to switch between Today, This month, This year, and All time.", "Home"),
    GuideCard("Find a transaction", "Search Transactions by person, account, category, amount, description, date, or type. Tap a result to see the full entry.", "Transactions"),
    GuideCard("Make accounts easy to spot", "Tap the logo slot on an Accounts tile to add a PNG and tint the card.", "Accounts"),
    GuideCard("Build a focused report", "Generate report lets you select multiple accounts, categories, types, or descriptions for a date range.", "Reports"),
    GuideCard("Keep a recovery copy", "Create an encrypted backup from Settings. Use the same password if you need to restore it.", "Settings")
)

@Composable
internal fun GuideDialog(mode: StartupGuide, tipIndex: Int, onHideTips: () -> Unit, onClose: () -> Unit) {
    val tour = mode == StartupGuide.TOUR
    var step by rememberSaveable(mode) { mutableIntStateOf(0) }
    val card = if (tour) tourCards[step] else startupTips[tipIndex]
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    GlassDialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 580.dp).clip(shape).background(colors.surfaceContainer)
                .glass().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(42.dp).glass(radius = 12), contentAlignment = Alignment.Center) {
                    if (tour && step == 0) Image(painterResource(R.drawable.ic_brand_mark), null)
                    else CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides colors.primary) {
                        FinanceIcon(card.icon)
                    }
                }
                Text(if (tour) "Guided tour · ${step + 1} of ${tourCards.size}" else "Startup tip",
                    Modifier.weight(1f), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                UtilityButton(UtilityIcon.CLEAR, label = if (tour) "Skip guided tour" else "Dismiss tip", onClick = onClose)
            }
            Text(card.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(card.detail, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            if (tour) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    tourCards.indices.forEach { index ->
                        Box(Modifier.weight(1f).height(4.dp).background(
                            if (index <= step) colors.primary else colors.outline.copy(alpha = .32f),
                            RoundedCornerShape(50)))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (step > 0) UtilityButton(UtilityIcon.BACK, label = "Previous step") { step-- }
                    HomeControl(if (step == tourCards.lastIndex) "Done" else "Next  ›", Modifier.weight(1f), selected = true) {
                        if (step == tourCards.lastIndex) onClose() else step++
                    }
                }
            } else {
                HomeControl("Got it", Modifier.fillMaxWidth(), selected = true, onClick = onClose)
                HomeControl("Hide startup tips", Modifier.fillMaxWidth(), onClick = onHideTips)
            }
        }
    }
}
