package org.personalfinance.ledger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun GlassBackdrop(appearance: Appearance) {
    val light = appearance == Appearance.LIGHT
    val teal = if (light) Color(0xFFA2E9DC) else Color(0xFF17483F)
    val violet = if (light) Color(0xFFD6C5FF) else Color(0xFF36244F)
    Canvas(Modifier.fillMaxSize().blur(32.dp)) {
        fun glow(color: Color, center: Offset, radius: Float) {
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .68f), Color.Transparent), center, radius),
                radius, center)
        }
        glow(teal, Offset(size.width * .14f, size.height * .12f), size.width * .68f)
        glow(violet, Offset(size.width * .88f, size.height * .78f), size.width * .82f)
    }
}

@Composable
internal fun Modifier.glass(radius: Int = 24, opacity: Float = .68f): Modifier {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(radius.dp)
    return clip(shape).background(
        Brush.verticalGradient(listOf(colors.surfaceContainerHigh.copy(alpha = opacity),
            colors.surfaceContainer.copy(alpha = opacity * .82f)))
    ).border(1.dp, colors.outline.copy(alpha = .28f), shape)
}

@Composable
internal fun GlassTabs(tabs: List<String>, selected: String, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val selectedIndex = tabs.indexOf(selected).coerceAtLeast(0)
    val currentIndex by rememberUpdatedState(selectedIndex)
    val selectTab by rememberUpdatedState(onSelect)
    val rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    var dragging by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableFloatStateOf(0f) }
    var releasePosition by remember { mutableStateOf<Float?>(null) }
    val indicatorPosition = remember { Animatable(selectedIndex.toFloat()) }
    LaunchedEffect(selectedIndex, dragging) {
        if (!dragging) {
            releasePosition?.let {
                indicatorPosition.snapTo(it)
                releasePosition = null
            }
            indicatorPosition.animateTo(selectedIndex.toFloat(), androidx.compose.animation.core.tween(NAV_MOTION_MS))
        }
    }
    val position = if (dragging) dragPosition else releasePosition ?: indicatorPosition.value

    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp)) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().glass(radius = 34, opacity = .86f)
                .selectableGroup().padding(5.dp)
        ) {
            val slotWidth = maxWidth / tabs.size
            val slotPixels = with(LocalDensity.current) { slotWidth.toPx() }
            val indicator = RoundedCornerShape(28.dp)
            Box(
                Modifier.offset(x = slotWidth * position).width(slotWidth).height(49.dp)
                    .padding(horizontal = 3.dp)
                    .background(colors.secondaryContainer.copy(alpha = .92f), indicator)
                    .border(1.dp, colors.onSecondaryContainer.copy(alpha = .18f), indicator)
            )
            Row(Modifier.fillMaxWidth()) {
                tabs.forEachIndexed { index, tab ->
                    val active = tab == selected
                    val label = if (tab == "Transactions") "Activity" else tab
                    val dragHandle = if (active) Modifier.pointerInput(tabs, slotPixels, rightToLeft) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                dragPosition = currentIndex.toFloat()
                                dragging = true
                            },
                            onDragCancel = {
                                releasePosition = dragPosition
                                dragging = false
                            },
                            onDragEnd = {
                                releasePosition = dragPosition
                                selectTab(tabs[dragPosition.roundToInt().coerceIn(tabs.indices)])
                                dragging = false
                            }
                        ) { change, distance ->
                            change.consume()
                            val delta = distance / slotPixels * if (rightToLeft) -1 else 1
                            dragPosition = tabDragPosition(dragPosition, delta, tabs.size)
                        }
                    } else Modifier
                    Box(
                        Modifier.weight(1f).height(49.dp).then(dragHandle)
                            .clip(indicator)
                            .selectable(active, role = Role.Tab) { selectTab(tab) }
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center
                    ) {
                        val highlighted = index == position.roundToInt()
                        val content = if (highlighted) colors.onSecondaryContainer else colors.onSurfaceVariant
                        CompositionLocalProvider(LocalContentColor provides content) { FinanceIcon(tab) }
                    }
                }
            }
        }
    }
}

internal fun tabDragPosition(current: Float, delta: Float, count: Int): Float =
    (current + delta).coerceIn(0f, (count - 1).toFloat())

@Composable
internal fun GlassAddButton(open: Boolean, onClick: () -> Unit) {
    val iconColor = MaterialTheme.colorScheme.primary
    val interactions = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(Modifier.pressMotion(interactions).size(48.dp).glass(radius = 24, opacity = .84f)
        .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = if (open) "Close transaction actions" else "Add transaction" },
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(20.dp)) {
            val inset = size.width * .15f
            val color = iconColor
            if (open) {
                drawLine(color, Offset(inset, inset), Offset(size.width - inset, size.height - inset), 2.dp.toPx())
                drawLine(color, Offset(size.width - inset, inset), Offset(inset, size.height - inset), 2.dp.toPx())
            } else {
                drawLine(color, Offset(inset, center.y), Offset(size.width - inset, center.y), 2.dp.toPx())
                drawLine(color, Offset(center.x, inset), Offset(center.x, size.height - inset), 2.dp.toPx())
            }
        }
    }
}

@Composable
internal fun GlassTransactionActions(showLoans: Boolean, onLoans: () -> Unit, onPick: (TransactionKind) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .glass(opacity = .9f).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!showLoans) Text("Add transaction", Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
        if (showLoans) {
            ActionRow("‹", "Lendings & Borrowings", transactionColor("LEND"), onLoans)
            listOf(TransactionKind.LEND, TransactionKind.BORROW, TransactionKind.RECEIVE_REPAYMENT,
                TransactionKind.MAKE_REPAYMENT).forEach { kind ->
                ActionRow(if (kind == TransactionKind.LEND || kind == TransactionKind.MAKE_REPAYMENT) "↗" else "↙",
                    kind.label, transactionColor(kind.name)) { onPick(kind) }
            }
        } else {
            ActionRow("↙", "Income", transactionColor("INCOME")) { onPick(TransactionKind.INCOME) }
            ActionRow("↗", "Expense", transactionColor("EXPENSE")) { onPick(TransactionKind.EXPENSE) }
            ActionRow("⇄", "Transfer", transactionColor("TRANSFER")) { onPick(TransactionKind.TRANSFER) }
            ActionRow("↔", "Lendings & Borrowings", transactionColor("LEND"), onLoans)
        }
    }
}

@Composable
private fun ActionRow(symbol: String, label: String, color: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().glass(radius = 16).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(color.copy(alpha = .16f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center) { Text(symbol, color = color) }
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
