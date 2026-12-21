package org.personalfinance.ledger

import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.math.BigInteger
import java.time.LocalDate

internal enum class HomePeriod(val label: String) {
    TODAY("Today"), MONTH("This month"), YEAR("This year"), ALL("All time");

    fun resolve(today: LocalDate, cutover: LocalDate, latest: LocalDate): ReportPeriod = when (this) {
        TODAY -> reportPeriod(PeriodMode.DAY, today, today, 1)
        MONTH -> reportPeriod(PeriodMode.MONTH, today, today, 1)
        YEAR -> reportPeriod(PeriodMode.CALENDAR, today, today, 1)
        ALL -> ReportPeriod(cutover, maxOf(today, cutover, latest).plusDays(1))
    }
}

@Composable
internal fun HomeScreen(
    dashboard: Dashboard, settings: LedgerSettings,
    accounts: List<AccountBalance>, loans: List<LoanBalance>, options: HomeOptions, onReport: () -> Unit
) {
    val today = LocalDate.now()
    val cutover = remember(settings.date) { LocalDate.parse(settings.date) }
    var selected by rememberSaveable(options.period) { mutableStateOf(options.period) }
    var showPeriods by rememberSaveable { mutableStateOf(false) }
    val key = DashboardRequest(selected, cutover, today)
    LaunchedEffect(key) { dashboard.select(key) }
    val result by dashboard.summary.collectAsStateWithLifecycle()
    val data = result?.takeIf { it.request == key }
    val leaders = if (options.showTopTransactions) data?.leaders.orEmpty() else emptyMap()
    val period = data?.period ?: selected.resolve(today, cutover, today)
    androidx.activity.compose.ReportDrawnWhen { data != null }
    val cashAndSavings = accounts.fold(zero) { total, account -> total + account.amount.toBigInteger() }
    val lending = loans.filter { it.direction == Direction.RECEIVABLE.name }
        .fold(zero) { total, loan -> total + loan.amount.toBigInteger() }
    val borrowing = loans.filter { it.direction == Direction.PAYABLE.name }
        .fold(zero) { total, loan -> total - loan.amount.toBigInteger() }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NetWorthCard(cashAndSavings + lending - borrowing, settings.date)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Cash flow", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            HomeControl("${selected.label}  ${if (showPeriods) "▴" else "▾"}", selected = showPeriods) {
                showPeriods = !showPeriods
            }
        }
        if (showPeriods) GlassDialog(onDismissRequest = { showPeriods = false }) {
            Column(Modifier.fillMaxWidth().glass(opacity = .98f).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UtilityButton(UtilityIcon.BACK) { showPeriods = false }
                ScreenHeading("Cash flow period")
                HomePeriod.entries.forEach { option ->
                    HomeControl(option.label, Modifier.fillMaxWidth(), selected = option == selected) {
                        selected = option
                        showPeriods = false
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CashFlowTile("Expenses", data?.expenses?.negate(), data?.trends?.expenses.orEmpty(), leaders["EXPENSE"].orEmpty(), Modifier.weight(1f), negative = true)
            CashFlowTile("Income", data?.income, data?.trends?.income.orEmpty(), leaders["INCOME"].orEmpty(), Modifier.weight(1f), negative = false)
        }
        Column(
            Modifier.fillMaxWidth().glass()
                .padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Lendings & Borrowings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            LoanRow("Owed to you", lending)
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .3f))
            LoanRow("You owe", -borrowing)
        }
        if (period.start < cutover) Text("Ledger coverage starts ${settings.date}.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HomeControl("Generate report  →", Modifier.fillMaxWidth(), selected = true, onClick = onReport)
    }
}

private fun signedPkr(amount: BigInteger): String =
    "PKR ${if (amount.signum() > 0) "+" else ""}${displayPkr(amount)}"

@Composable
private fun CashFlowTile(
    title: String, amount: BigInteger?, points: List<BigInteger>, leaders: List<CategoryTotal>,
    modifier: Modifier, negative: Boolean
) {
    val color = transactionColor(if (negative) "EXPENSE" else "INCOME")
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier.fillMaxHeight().glass()
            .border(1.dp, color.copy(alpha = .3f), shape).padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Sparkline(points, color, Modifier.fillMaxWidth().weight(1f).padding(bottom = 4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(amount?.let(::signedPkr) ?: "…", color = color,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (leaders.isNotEmpty()) {
            Column(Modifier.padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                HorizontalDivider(color = color.copy(alpha = .24f))
                leaders.forEach { category ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(category.label,
                            Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(signedPkr(category.amount).removePrefix("PKR "),
                            color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun Sparkline(points: List<BigInteger>, color: Color, modifier: Modifier) {
    // Build geometry once per size or series. Only the clip changes during a reveal.
    val progress = remember(points) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(progress) {
        if (points.isNotEmpty()) progress.animateTo(1f, androidx.compose.animation.core.tween(
            480, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    Box(modifier.drawWithCache {
        val peak = points.maxOrNull()?.toDouble()?.coerceAtLeast(1.0) ?: 1.0
        val top = 3.dp.toPx()
        val bottom = (size.height - top).coerceAtLeast(top)
        val path = Path()
        var point = Offset.Zero
        points.forEachIndexed { index, amount ->
            val x = if (points.size == 1) size.width / 2 else size.width * index / (points.size - 1)
            val y = bottom - (bottom - top) * (amount.toDouble() / peak).toFloat().coerceIn(0f, 1f)
            point = Offset(x, y)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind {
            clipRect(right = size.width * progress.value) {
                if (points.size == 1) drawCircle(color, 2.dp.toPx(), point)
                else drawPath(path, color, style = stroke)
            }
        }
    })
}

@Composable
private fun LoanRow(title: String, amount: BigInteger) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(signedPkr(amount), color = if (amount.signum() == 0) MaterialTheme.colorScheme.onSurfaceVariant else
            transactionColor(if (amount.signum() > 0) "INCOME" else "EXPENSE"), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun HomeControl(
    label: String, modifier: Modifier = Modifier, selected: Boolean = false,
    enabled: Boolean = true, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val surface by androidx.compose.animation.animateColorAsState(
        if (selected) colors.primaryContainer else colors.surfaceContainer,
        androidx.compose.animation.core.tween(CONTROL_MOTION_MS), label = "Control selection"
    )
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.pressMotion(interactions).clip(shape).background(surface)
            .clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = (if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
            .copy(alpha = if (enabled) 1f else .45f),
            style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
internal fun HomeDateField(label: String, value: String, update: (String) -> Unit) {
    GlassField("$label · YYYY-MM-DD", value, onChange = update)
}
