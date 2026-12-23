package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.zouhu.speedlimit.domain.engine.TrafficLightResolver
import com.zouhu.speedlimit.domain.model.TrafficLightFlow
import com.zouhu.speedlimit.domain.model.TrafficLightInfo
import com.zouhu.speedlimit.domain.model.TrafficLightState
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import kotlinx.coroutines.delay

private data class LightRow(
    val flow: TrafficLightFlow?,
    val state: TrafficLightState,
    val seconds: Int?,
)

private fun resolveLightRows(info: TrafficLightInfo?, nowMs: Long): List<LightRow> {
    if (info == null || info.distanceM > 300.0) return emptyList()
    val directions = info.directions
    return if (directions.isNotEmpty()) {
        directions
            .sortedBy { it.flow.ordinal }
            .mapNotNull { direction ->
                val reading = TrafficLightResolver.resolve(
                    TrafficLightInfo(
                        distanceM = info.distanceM,
                        timestampMs = info.timestampMs,
                        phases = direction.phases,
                    ),
                    nowMs,
                ) ?: return@mapNotNull null
                if (reading.state == TrafficLightState.OFF ||
                    reading.state == TrafficLightState.UNKNOWN
                ) {
                    null
                } else {
                    LightRow(direction.flow, reading.state, reading.seconds)
                }
            }
    } else {
        val reading = TrafficLightResolver.resolve(info, nowMs)
        if (reading == null ||
            reading.state == TrafficLightState.OFF ||
            reading.state == TrafficLightState.UNKNOWN
        ) {
            emptyList()
        } else {
            listOf(LightRow(null, reading.state, reading.seconds))
        }
    }
}

@Composable
fun TrafficLightCapsule(
    info: TrafficLightInfo?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    spacious: Boolean = false,
    fromTop: Boolean = false,
    active: Boolean = true,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val lifecycleOwner = LocalLifecycleOwner.current
    val inRange = info != null && info.distanceM <= 300.0
    var rows by remember(info) {
        mutableStateOf(resolveLightRows(info, System.currentTimeMillis()))
    }

    // Local wall-clock countdown ticker: paused while off-layout (`!active`) without clearing
    // `rows` so returning to the screen never flashes empty on Frame 0, and skipped when out of
    // range (>300 m). Deduplicated on LightRow equality so Compose recomposes at most 1 Hz.
    LaunchedEffect(info, inRange, active, lifecycleOwner) {
        if (!inRange) {
            if (rows.isNotEmpty()) rows = emptyList()
            return@LaunchedEffect
        }
        if (!active) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val next = resolveLightRows(info, System.currentTimeMillis())
                if (next != rows) rows = next
                delay(250)
            }
        }
    }

    val visible = inRange && rows.isNotEmpty()
    // Only run the infinite flashing transition when a flashing-yellow light is actually on screen.
    val flashState = rememberFlashingAlphaState(
        active = active && visible && rows.any { it.state == TrafficLightState.FLASHING_YELLOW },
    )
    val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
    val enterScale = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring)
    val enterSlide = SlmMotion.motionOrSnap<IntOffset>(reducedMotion, SlmMotion.snappySpring())
    val exitScale = SlmMotion.motionOrSnap(reducedMotion, tween<Float>(140))

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(enterFade) +
            scaleIn(enterScale, initialScale = 0.94f) +
            slideInVertically(enterSlide) { if (fromTop) -it / 3 else it / 3 },
        exit = fadeOut(exitFade) +
            scaleOut(exitScale, targetScale = 0.96f),
    ) {
        val capsuleShape = if (rows.size > 1) SlmShapes.lg else SlmShapes.pill
        Column(
            modifier = Modifier
                .padding(top = if (fromTop) 0.dp else if (compact) 8.dp else 10.dp)
                .slmFloatingCard(shape = capsuleShape, strongBorder = true)
                .animateContentSize(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring()))
                .padding(
                    horizontal = when {
                        compact -> 13.dp
                        spacious -> 18.dp
                        else -> 16.dp
                    },
                    vertical = when {
                        compact -> 8.dp
                        spacious -> 11.dp
                        else -> 10.dp
                    },
                ),
            verticalArrangement = Arrangement.spacedBy(if (rows.size > 1) 5.dp else 0.dp),
        ) {
            rows.forEach { row ->
                LightLine(
                    row = row,
                    flashState = if (row.state == TrafficLightState.FLASHING_YELLOW) flashState else null,
                    compact = compact,
                    spacious = spacious,
                    showFlow = row.flow != null,
                )
            }
        }
    }
}

@Composable
private fun LightLine(
    row: LightRow,
    flashState: State<Float>?,
    compact: Boolean,
    spacious: Boolean,
    showFlow: Boolean,
) {
    val colors = LocalSlmColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(
            when {
                compact -> 5.dp
                spacious -> 7.dp
                else -> 6.dp
            },
        ),
    ) {
        if (showFlow && row.flow != null) {
            FlowGlyph(
                flow = row.flow,
                color = colors.text.copy(alpha = 0.66f),
                size = when {
                    compact -> 11.dp
                    spacious -> 15.dp
                    else -> 14.dp
                },
            )
            Spacer(Modifier.width(if (compact) 1.dp else 2.dp))
        }
        // Driving readability: 10dp floor in compact, 14dp when space is abundant.
        val dotSize = when {
            compact -> 10.dp
            spacious -> 14.dp
            else -> 13.dp
        }
        LightDot(
            lit = row.state == TrafficLightState.RED,
            color = colors.red,
            flashState = null,
            size = dotSize,
        )
        LightDot(
            lit = row.state == TrafficLightState.YELLOW ||
                row.state == TrafficLightState.FLASHING_YELLOW,
            color = colors.amber,
            flashState = flashState,
            size = dotSize,
        )
        LightDot(
            lit = row.state == TrafficLightState.GREEN,
            color = colors.green,
            flashState = null,
            size = dotSize,
        )
        val (stateText, stateColor) = when (row.state) {
            TrafficLightState.RED -> "红" to colors.red
            TrafficLightState.YELLOW -> "黄" to colors.amber
            TrafficLightState.FLASHING_YELLOW -> "黄闪" to colors.amber
            TrafficLightState.GREEN -> "绿" to colors.green
            else -> "" to colors.muted
        }
        if (stateText.isNotEmpty()) {
            Spacer(Modifier.width(if (compact) 1.dp else 2.dp))
            Text(
                text = stateText,
                color = stateColor,
                style = SlmTypography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    alpha = if (row.state == TrafficLightState.FLASHING_YELLOW && flashState != null) {
                        flashState.value
                    } else {
                        1f
                    }
                },
            )
        }
        if (row.state != TrafficLightState.FLASHING_YELLOW &&
            row.seconds != null && row.seconds > 0
        ) {
            Spacer(Modifier.width(if (compact) 2.dp else 3.dp))
            Text(
                text = row.seconds.toString(),
                color = colors.text,
                style = SlmTypeTokens.tabular.copy(
                    fontSize = when {
                        compact -> 15.sp
                        spacious -> 20.sp
                        else -> 18.sp
                    },
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun FlowGlyph(
    flow: TrafficLightFlow,
    color: Color,
    size: Dp,
) {
    // The direction was conveyed only by an 11-14dp vector arrow; screen readers and
    // colour-blind users had no other channel. Pure semantics, no visual change.
    val label = when (flow) {
        TrafficLightFlow.STRAIGHT -> "直行"
        TrafficLightFlow.LEFT -> "左转"
        TrafficLightFlow.RIGHT -> "右转"
        TrafficLightFlow.UTURN -> "掉头"
        TrafficLightFlow.OTHER -> "其他方向"
    }
    Canvas(Modifier.size(size).semantics { contentDescription = label }) {
        val w = this.size.width
        val h = this.size.height
        val c = w / 2f
        val stroke = 1.5.dp.toPx()
        val cap = StrokeCap.Round
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(color, Offset(x1, y1), Offset(x2, y2), strokeWidth = stroke, cap = cap)
        }
        when (flow) {
            TrafficLightFlow.STRAIGHT -> {
                line(c, h * 0.86f, c, h * 0.18f)
                line(c, h * 0.18f, c - w * 0.20f, h * 0.40f)
                line(c, h * 0.18f, c + w * 0.20f, h * 0.40f)
            }
            TrafficLightFlow.LEFT -> {
                line(w * 0.88f, c, w * 0.16f, c)
                line(w * 0.16f, c, w * 0.38f, c - h * 0.22f)
                line(w * 0.16f, c, w * 0.38f, c + h * 0.22f)
            }
            TrafficLightFlow.RIGHT -> {
                line(w * 0.12f, c, w * 0.84f, c)
                line(w * 0.84f, c, w * 0.62f, c - h * 0.22f)
                line(w * 0.84f, c, w * 0.62f, c + h * 0.22f)
            }
            TrafficLightFlow.UTURN -> {
                line(w * 0.72f, h * 0.86f, w * 0.72f, h * 0.42f)
                line(w * 0.72f, h * 0.42f, w * 0.34f, h * 0.42f)
                line(w * 0.34f, h * 0.42f, w * 0.34f, h * 0.70f)
                line(w * 0.34f, h * 0.70f, w * 0.18f, h * 0.54f)
                line(w * 0.34f, h * 0.70f, w * 0.50f, h * 0.54f)
            }
            TrafficLightFlow.OTHER -> {
                drawCircle(color, radius = w * 0.12f, center = Offset(c, c))
            }
        }
    }
}

@Composable
private fun rememberFlashingAlphaState(active: Boolean): State<Float> {
    val reducedMotion = rememberReducedMotion()
    if (!active || reducedMotion) {
        return remember { mutableFloatStateOf(1f) }
    }
    val transition = rememberInfiniteTransition(label = "trafficLightFlash")
    return transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = SlmMotion.SineBreathEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "trafficLightFlashAlpha",
    )
}

@Composable
private fun LightDot(
    lit: Boolean,
    color: Color,
    flashState: State<Float>?,
    size: Dp = 8.dp,
) {
    val colors = LocalSlmColors.current
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                alpha = if (lit && flashState != null) flashState.value else 1f
            }
            .clip(CircleShape)
            .background(if (lit) color else colors.text.copy(alpha = 0.12f)),
    )
}
