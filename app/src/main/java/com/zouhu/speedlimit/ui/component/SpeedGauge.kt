package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion

/** Full-scale speed for the main speedometer arc: 80 km/h sits at exact mid-left (180°). */
internal const val SPEED_GAUGE_MAX_KMH = 160f
internal const val SPEED_GAUGE_START_ANGLE_DEG = 45f
internal const val SPEED_GAUGE_SWEEP_ANGLE_DEG = 270f

/** Canvas angle (degrees, 0° = 3 o'clock, clockwise) corresponding to [speedKmh] on the gauge. */
internal fun speedGaugeAngleDeg(speedKmh: Float): Float {
    val frac = (speedKmh / SPEED_GAUGE_MAX_KMH).coerceIn(0f, 1f)
    return SPEED_GAUGE_START_ANGLE_DEG + SPEED_GAUGE_SWEEP_ANGLE_DEG * frac
}

@Composable
fun SpeedGauge(
    speedKmh: Int,
    overSpeed: OverSpeedState,
    modifier: Modifier = Modifier,
    diameter: Dp = 296.dp,
    hasSpeed: Boolean = true,
    animateInfinite: Boolean = true,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val targetFrac = if (hasSpeed) (speedKmh / SPEED_GAUGE_MAX_KMH).coerceIn(0f, 1f) else 0f
    val fracState = animateFloatAsState(
        targetValue = targetFrac,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.GaugeSpring),
        label = "speedGaugeFrac",
    )
    val over = hasSpeed && (overSpeed == OverSpeedState.OVER || overSpeed == OverSpeedState.SEVERE)
    val severe = hasSpeed && overSpeed == OverSpeedState.SEVERE
    val overState = animateFloatAsState(
        targetValue = if (over) 1f else 0f,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec),
        label = "speedGaugeOver",
    )
    val pulseState = rememberSeverePulseAlpha(active = severe && animateInfinite, label = "gaugeSevere")
    val searchingState = rememberSearchingBreathAlpha(active = !hasSpeed && animateInfinite, label = "gaugeSearching")
    val severeScale = remember { Animatable(1f) }
    LaunchedEffect(severe, reducedMotion) {
        if (severe && !reducedMotion) {
            severeScale.snapTo(1.035f)
            severeScale.animateTo(1f, SlmMotion.SnappySpring)
        } else {
            severeScale.snapTo(1f)
        }
    }

    val numColor by animateColorAsState(
        targetValue = when {
            !hasSpeed -> colors.muted
            over -> colors.red
            else -> colors.text
        },
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
        label = "speedGaugeNumColor",
    )
    val track = colors.gaugeTrack
    val accent = colors.accent
    val blue = colors.blue
    val red = colors.red
    val density = LocalDensity.current
    val numberSize = with(density) { (diameter * 0.365f).toSp() }
    val unitSize = with(density) { 12.dp.toSp() }
    val compact = diameter < 220.dp

    Box(
        modifier
            .size(diameter)
            .graphicsLayer {
                val s = severeScale.value
                scaleX = s
                scaleY = s
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = diameter.toPx() * 0.0405f
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            val trackAlpha = if (hasSpeed) 1f else searchingState.value
            drawArc(
                color = track,
                startAngle = SPEED_GAUGE_START_ANGLE_DEG,
                sweepAngle = SPEED_GAUGE_SWEEP_ANGLE_DEG,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                alpha = trackAlpha,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            val frac = fracState.value
            if (frac > 0.001f) {
                val overT = overState.value
                val startColor = lerp(accent, red, overT)
                val endColor = lerp(blue, red, overT)
                drawArc(
                    brush = Brush.linearGradient(listOf(startColor, endColor)),
                    startAngle = SPEED_GAUGE_START_ANGLE_DEG,
                    sweepAngle = SPEED_GAUGE_SWEEP_ANGLE_DEG * frac,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    alpha = pulseState.value,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(
                targetState = hasSpeed,
                transitionSpec = {
                    val enterSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
                    val exitSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
                    fadeIn(enterSpec) togetherWith fadeOut(exitSpec)
                },
                label = "speedGaugeReadoutMode",
            ) { live ->
                Text(
                    text = if (live) speedKmh.toString() else "—",
                    color = numColor,
                    style = SlmTypeTokens.heroNumber(numberSize, FontWeight.Light),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer {
                        alpha = if (live) pulseState.value else searchingState.value
                    },
                )
            }
            Text(
                text = "KM/H",
                color = colors.muted,
                style = SlmTypography.labelSmall.copy(
                    fontSize = unitSize,
                    lineHeight = unitSize,
                    letterSpacing = 3.sp,
                ),
                maxLines = 1,
                softWrap = false,
                // Compensate for trailing 3sp letter-spacing so the unit sits optically centered.
                modifier = Modifier.padding(
                    top = if (compact) 6.dp else 12.dp,
                    start = 1.5.dp,
                ),
            )
            Box(
                modifier = Modifier
                    .padding(top = if (compact) 10.dp else 18.dp)
                    .height(if (compact) 22.dp else 27.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (hasSpeed) {
                    StatusBadge(
                        state = overSpeed,
                        compact = compact,
                        pulseAlpha = pulseState,
                    )
                }
            }
        }
    }
}

/**
 * Draw-phase synchronized sine breathing alpha for SEVERE overspeed warnings.
 * Returns `State<Float>` so callers read `.value` only inside `Canvas` or `graphicsLayer`
 * (zero recomposition per frame) and automatically stays solid under reduced motion.
 */
@Composable
internal fun rememberSeverePulseAlpha(active: Boolean, label: String): State<Float> {
    val reducedMotion = rememberReducedMotion()
    if (!active || reducedMotion) {
        return remember { mutableFloatStateOf(1f) }
    }
    val infinite = rememberInfiniteTransition(label = label)
    return infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0.56f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = SlmMotion.SineBreathEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "${label}_alpha",
    )
}

@Composable
private fun rememberSearchingBreathAlpha(active: Boolean, label: String): State<Float> {
    val reducedMotion = rememberReducedMotion()
    if (!active) {
        return remember { mutableFloatStateOf(1f) }
    }
    if (reducedMotion) {
        return remember { mutableFloatStateOf(0.60f) }
    }
    val infinite = rememberInfiniteTransition(label = label)
    return infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = SlmMotion.SineBreathEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "${label}_alpha",
    )
}
