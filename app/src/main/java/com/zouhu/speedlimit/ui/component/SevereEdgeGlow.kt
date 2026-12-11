package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion

/**
 * Full-screen four-edge severe overspeed warning glow shared by Home Cruise and Navigation HUD.
 *
 * Pure draw-only [Canvas] with no pointer input modifiers so it remains 100% touch-transparent;
 * reads [pulseAlpha] and visibility inside the draw phase for zero per-frame recomposition.
 */
@Composable
internal fun SevereEdgeGlow(
    active: Boolean,
    pulseAlpha: State<Float>,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val visState = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = SlmMotion.motionOrSnap(
            reducedMotion,
            if (active) SlmMotion.FadeInSpec else SlmMotion.FadeOutSpec,
        ),
        label = "severeEdgeVis",
    )
    val red = colors.red
    Canvas(modifier.fillMaxSize()) {
        val vis = visState.value
        if (vis <= 0.001f) return@Canvas
        val pulse = pulseAlpha.value
        val bandPx = 28.dp.toPx().coerceAtMost(size.minDimension * 0.25f)
        val strokePx = 2.5.dp.toPx()
        val edgeColor = red.copy(alpha = 0.44f * pulse * vis)
        val strokeColor = red.copy(alpha = 0.72f * pulse * vis)

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(edgeColor, Color.Transparent),
                startY = 0f,
                endY = bandPx,
            ),
            topLeft = Offset.Zero,
            size = Size(size.width, bandPx),
        )
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, edgeColor),
                startY = size.height - bandPx,
                endY = size.height,
            ),
            topLeft = Offset(0f, size.height - bandPx),
            size = Size(size.width, bandPx),
        )
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(edgeColor, Color.Transparent),
                startX = 0f,
                endX = bandPx,
            ),
            topLeft = Offset.Zero,
            size = Size(bandPx, size.height),
        )
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, edgeColor),
                startX = size.width - bandPx,
                endX = size.width,
            ),
            topLeft = Offset(size.width - bandPx, 0f),
            size = Size(bandPx, size.height),
        )
        val inset = strokePx / 2f
        drawRect(
            color = strokeColor,
            topLeft = Offset(inset, inset),
            size = Size(size.width - strokePx, size.height - strokePx),
            style = Stroke(width = strokePx),
        )
    }
}
