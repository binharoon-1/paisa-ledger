package org.personalfinance.ledger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigInteger
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

internal enum class Appearance(val label: String) { AMOLED("AMOLED"), NIGHT("Midnight"), LIGHT("Light") }

internal fun financeColors(appearance: Appearance): ColorScheme = when (appearance) {
    Appearance.AMOLED, Appearance.NIGHT -> darkColorScheme(
        primary = Color(0xFF89ECD5), onPrimary = Color(0xFF00382D),
        primaryContainer = Color(0xFF163E3B), onPrimaryContainer = Color(0xFFB3F6E6),
        secondaryContainer = Color(0xFF30284B), onSecondaryContainer = Color(0xFFE9DAFF),
        tertiary = Color(0xFFFFC486),
        background = if (appearance == Appearance.AMOLED) Color.Black else Color(0xFF101529),
        surface = if (appearance == Appearance.AMOLED) Color.Black else Color(0xFF101529),
        surfaceContainer = Color(0xFF151D2D), surfaceContainerHigh = Color(0xFF202B40),
        onSurface = Color(0xFFF4F5FB), onSurfaceVariant = Color(0xFFBCC7DB), outline = Color(0xFF7D8CA7)
    )
    Appearance.LIGHT -> lightColorScheme(
        primary = Color(0xFF006858), onPrimary = Color.White,
        primaryContainer = Color(0xFFB6F3E4), onPrimaryContainer = Color(0xFF00382D),
        secondaryContainer = Color(0xFFECE2FF), onSecondaryContainer = Color(0xFF332455),
        tertiary = Color(0xFF814A10), background = Color(0xFFF5F7FF), surface = Color(0xFFF5F7FF),
        surfaceContainer = Color(0xFFE7EDFA), surfaceContainerHigh = Color(0xFFDEE7F8),
        onSurface = Color(0xFF17223A), onSurfaceVariant = Color(0xFF435371)
    )
}

@Composable
internal fun FinanceIcon(tab: String) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(23.dp)) {
        fun path(vararg points: Pair<Float, Float>) {
            val outline = Path()
            points.forEachIndexed { index, point ->
                val x = point.first * size.width / 24
                val y = point.second * size.height / 24
                if (index == 0) outline.moveTo(x, y) else outline.lineTo(x, y)
            }
            drawPath(outline, color, style = Stroke(1.7.dp.toPx()))
        }
        when (tab) {
            "Home" -> path(3f to 11f, 12f to 4f, 21f to 11f, 19f to 11f, 19f to 20f, 5f to 20f, 5f to 11f)
            "Transactions" -> {
                path(3f to 8f, 20f to 8f, 16f to 4f)
                path(21f to 16f, 4f to 16f, 8f to 20f)
            }
            "Accounts" -> {
                path(3f to 6f, 21f to 6f, 21f to 19f, 3f to 19f, 3f to 6f)
                path(3f to 10f, 21f to 10f)
                path(6f to 15f, 10f to 15f)
            }
            "Loans" -> {
                drawCircle(color, size.width * .15f, Offset(size.width * .5f, size.height * .28f), style = Stroke(1.7.dp.toPx()))
                path(4f to 20f, 4f to 17f, 8f to 13f, 16f to 13f, 20f to 17f, 20f to 20f, 4f to 20f)
            }
            "Reports" -> {
                path(4f to 4f, 4f to 20f, 21f to 20f)
                path(8f to 16f, 12f to 11f, 15f to 13f, 21f to 6f)
            }
            else -> for (index in 0..2) {
                val y = 6f + index * 6f
                path(3f to y, 21f to y)
                drawCircle(color, 2.1.dp.toPx(), Offset(size.width * (if (index % 2 == 0) .32f else .68f), size.height * y / 24))
            }
        }
    }
}

@Composable
internal fun ScreenHeading(title: String) {
    Text(title, color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
}

@Composable
internal fun FinanceTile(title: String, detail: String, value: String? = null, highlighted: Boolean = false, valueColor: Color = Color.Unspecified) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().glass(radius = 20, opacity = if (highlighted) .92f else .70f)) {
        CompositionLocalProvider(LocalContentColor provides
            if (highlighted) colors.onSecondaryContainer else colors.onSurface) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (value != null) Text(value, color = valueColor, style = MaterialTheme.typography.titleLarge)
                if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun NetWorthCard(netWorth: BigInteger, openingDate: String) {
    Column(
        Modifier.fillMaxWidth().background(
            Brush.linearGradient(listOf(Color(0xFF143C4B), Color(0xFF263862), Color(0xFF4C3268))),
            RoundedCornerShape(28.dp)
        ).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Net worth", color = Color(0xFFADF4DE), style = MaterialTheme.typography.titleMedium)
        Text("PKR ${displayPkr(netWorth)}", color = Color.White,
            style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("Ledger since $openingDate", color = Color(0xFFE0DDF5), style = MaterialTheme.typography.bodyMedium)
    }
}

internal data class HomeOptions(val period: HomePeriod, val showTopTransactions: Boolean)

@Composable
internal fun SettingsContent(
    appearance: Appearance, glowEnabled: Boolean, fiscalMonth: Int,
    homeOptions: HomeOptions, onHomeOptions: (HomeOptions) -> Unit,
    tipsEnabled: Boolean, onTips: (Boolean) -> Unit, onTour: () -> Unit,
    onAppearance: (Appearance) -> Unit, onGlow: (Boolean) -> Unit,
    onMonth: (Int) -> Unit, onCategories: () -> Unit, onBackup: () -> Unit, onAnalytics: () -> Unit
) {
    SettingsPanel("Appearance", "✦") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Appearance.entries.forEach {
                HomeControl(it.label, selected = it == appearance) { onAppearance(it) }
            }
        }
        SettingsToggle("Background glow", glowEnabled, onGlow)
    }
    SettingsPanel("Home dashboard", "⌂") {
        Text("Default cash-flow period", style = MaterialTheme.typography.labelLarge)
        Choice("Cash-flow period", homeOptions.period.name, HomePeriod.entries.map { it.name to it.label }) {
            onHomeOptions(homeOptions.copy(period = HomePeriod.valueOf(it)))
        }
        SettingsToggle("Show top categories", homeOptions.showTopTransactions) {
            onHomeOptions(homeOptions.copy(showTopTransactions = it))
        }
    }
    SettingsPanel("Reporting", "▥") {
        Text("Financial-year start month", style = MaterialTheme.typography.labelLarge)
        Choice("Start month", fiscalMonth.toString(),
            Month.entries.map { it.value.toString() to it.getDisplayName(TextStyle.FULL, Locale.getDefault()) }
        ) { onMonth(it.toInt()) }
        HomeControl("Financial reports  ›", Modifier.fillMaxWidth(), onClick = onAnalytics)
    }
    SettingsPanel("Ledger and data", "▤") {
        HomeControl("Manage categories  ›", Modifier.fillMaxWidth(), onClick = onCategories)
        HomeControl("Backup and restore  ›", Modifier.fillMaxWidth(), onClick = onBackup)
    }
    ReleaseSettings()
    SettingsPanel("Help", "?") {
        SettingsToggle("Show startup tips", tipsEnabled, onTips)
        HomeControl("Replay guided tour  ›", Modifier.fillMaxWidth(), onClick = onTour)
    }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Paisa Ledger", Modifier.align(Alignment.CenterVertically),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Row(
            Modifier.align(Alignment.CenterVertically).clickable(role = Role.Button) {
                uriHandler.openUri("https://github.com/binharoon-1/paisa-ledger")
            }.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val color = MaterialTheme.colorScheme.primary
            Canvas(Modifier.size(14.dp)) {
                val logo = Path().apply {
                    moveTo(size.width * .18f, size.height * .48f)
                    lineTo(size.width * .18f, size.height * .23f)
                    lineTo(size.width * .37f, size.height * .32f)
                    lineTo(size.width * .63f, size.height * .32f)
                    lineTo(size.width * .82f, size.height * .23f)
                    lineTo(size.width * .82f, size.height * .48f)
                    cubicTo(size.width, size.height * .85f, 0f, size.height * .85f, size.width * .18f, size.height * .48f)
                    close()
                }
                drawCircle(color, style = Stroke(1.dp.toPx()))
                drawPath(logo, color)
            }
            Text("GitHub", color = color, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun SettingsPanel(title: String, icon: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().glass().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(34.dp).glass(radius = 10), contentAlignment = Alignment.Center) {
                Text(icon, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        content()
    }
}

@Composable
private fun SettingsToggle(label: String, checked: Boolean, update: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = update),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        val colors = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(50)
        val knob = androidx.compose.animation.core.animateDpAsState(
            if (checked) 18.dp else 0.dp, androidx.compose.animation.core.tween(CONTROL_MOTION_MS),
            label = "Switch thumb")
        val track = androidx.compose.animation.animateColorAsState(
            if (checked) colors.primaryContainer else colors.surfaceContainerHigh,
            androidx.compose.animation.core.tween(CONTROL_MOTION_MS), label = "Switch track")
        val thumb = androidx.compose.animation.animateColorAsState(
            if (checked) colors.primary else colors.outline,
            androidx.compose.animation.core.tween(CONTROL_MOTION_MS), label = "Switch color")
        Box(Modifier.size(width = 44.dp, height = 26.dp)
            .background(track.value, shape)
            .padding(4.dp), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(knob.value.roundToPx(), 0) }.size(18.dp).background(thumb.value, shape))
        }
    }
}

@Composable
internal fun PageHeader(title: String, onBack: (() -> Unit)? = null, onAdd: (() -> Unit)? = null, brand: Boolean = false, menuOpen: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) UtilityButton(UtilityIcon.BACK, onClick = onBack)
        if (brand) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(44.dp).background(Color(0xFF131B32), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Image(
                        androidx.compose.ui.res.painterResource(R.drawable.ic_brand_mark), null,
                        Modifier.fillMaxSize()
                    )
                }
                Column {
                    Text("Paisa Ledger", color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        } else {
            Box(Modifier.weight(1f)) { ScreenHeading(title) }
        }
        if (onAdd != null) GlassAddButton(menuOpen, onAdd)
    }
}


@Composable
internal fun EmptyLedgerPanel(icon: String, title: String, body: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().glass().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(40.dp).glass(radius = 12), contentAlignment = Alignment.Center) { FinanceIcon(icon) }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HomeControl(action, Modifier.fillMaxWidth(), selected = true, onClick = onAction)
    }
}
