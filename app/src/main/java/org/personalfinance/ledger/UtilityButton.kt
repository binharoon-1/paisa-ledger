package org.personalfinance.ledger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal enum class UtilityIcon(val label: String) {
    BACK("Back"), SEARCH("Search"), SELECT_ALL("Select all"), CLEAR("Clear selection"), DONE("Done"), EDIT("Edit transaction"), VOID("Void transaction")
}

@Composable
internal fun UtilityButton(
    icon: UtilityIcon, enabled: Boolean = true, selected: Boolean = false,
    label: String = icon.label, compact: Boolean = false, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val tint = if (selected) colors.primary else colors.onSurface
    Box(
        Modifier.pressMotion(interactions).size(if (compact) 36.dp else 48.dp).glass(radius = if (compact) 12 else 16)
            .clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        UtilityGlyph(icon, tint.copy(alpha = if (enabled) 1f else .45f),
            Modifier.size(if (compact) 16.dp else 22.dp))
    }
}

@Composable
internal fun UtilityGlyph(icon: UtilityIcon, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = 1.8.dp.toPx()
        fun point(x: Float, y: Float) = Offset(size.width * x, size.height * y)
        fun line(x: Float, y: Float, endX: Float, endY: Float) =
            drawLine(color, point(x, y), point(endX, endY), stroke, StrokeCap.Round)
        when (icon) {
            UtilityIcon.BACK -> {
                line(.18f, .5f, .82f, .5f)
                line(.18f, .5f, .49f, .19f)
                line(.18f, .5f, .49f, .81f)
            }
            UtilityIcon.SEARCH -> {
                drawCircle(color, size.width * .26f, point(.4f, .4f), style = Stroke(stroke))
                line(.59f, .59f, .83f, .83f)
            }
            UtilityIcon.SELECT_ALL -> {
                line(.19f, .23f, .63f, .23f)
                line(.19f, .23f, .19f, .77f)
                line(.19f, .77f, .71f, .77f)
                line(.41f, .48f, .57f, .63f)
                line(.57f, .63f, .86f, .32f)
            }
            UtilityIcon.CLEAR -> {
                line(.24f, .24f, .76f, .76f)
                line(.76f, .24f, .24f, .76f)
            }
            UtilityIcon.EDIT -> {
                line(.22f, .78f, .27f, .58f)
                line(.27f, .58f, .68f, .17f)
                line(.68f, .17f, .83f, .32f)
                line(.83f, .32f, .42f, .73f)
                line(.42f, .73f, .22f, .78f)
            }
            UtilityIcon.VOID -> {
                drawCircle(color, size.width * .34f, center, style = Stroke(stroke))
                line(.27f, .73f, .73f, .27f)
            }
            UtilityIcon.DONE -> {
                line(.18f, .51f, .41f, .74f)
                line(.41f, .74f, .83f, .27f)
            }
        }
    }
}
