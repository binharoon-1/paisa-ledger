package org.personalfinance.ledger

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

internal const val NAV_MOTION_MS = 330
internal const val CONTROL_MOTION_MS = 190

private val travel = CubicBezierEasing(.22f, .06f, .18f, 1f)
internal fun navigationTween() = tween<Float>(NAV_MOTION_MS, easing = travel)

@Composable
internal fun Modifier.revealPage(key: Any?, dialog: Boolean = false, direction: Int = 0): Modifier {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(progress) {
        // Start the clock after initial layout so composition cannot consume the entrance.
        withFrameNanos { }
        progress.animateTo(1f, navigationTween())
    }
    return graphicsLayer {
        val fraction = progress.value
        val remaining = 1f - fraction
        alpha = 1f - (if (dialog) .60f else .42f) * remaining
        translationX = direction * 34.dp.toPx() * remaining
        translationY = if (direction == 0) (if (dialog) 24.dp else 18.dp).toPx() * remaining else 0f
        scaleX = 1f - (if (dialog) .06f else .018f) * remaining
        scaleY = scaleX
    }
}

@Composable
internal fun Modifier.pressMotion(interactions: MutableInteractionSource): Modifier {
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) .954f else 1f,
        tween(if (pressed) 80 else CONTROL_MOTION_MS, easing = LinearOutSlowInEasing),
        label = "Control press"
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
