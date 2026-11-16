package org.personalfinance.ledger

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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

internal const val NAV_MOTION_MS = 200
internal const val CONTROL_MOTION_MS = 120

@Composable
internal fun Modifier.revealPage(key: Any?, dialog: Boolean = false): Modifier {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(progress) {
        progress.animateTo(1f, tween(NAV_MOTION_MS, easing = FastOutSlowInEasing))
    }
    return graphicsLayer {
        val fraction = progress.value
        alpha = .78f + .22f * fraction
        translationY = (if (dialog) 10.dp else 6.dp).toPx() * (1f - fraction)
        if (dialog) {
            scaleX = .97f + .03f * fraction
            scaleY = scaleX
        }
    }
}

@Composable
internal fun Modifier.pressMotion(interactions: MutableInteractionSource): Modifier {
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) .975f else 1f,
        tween(CONTROL_MOTION_MS, easing = FastOutSlowInEasing),
        label = "Control press"
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
