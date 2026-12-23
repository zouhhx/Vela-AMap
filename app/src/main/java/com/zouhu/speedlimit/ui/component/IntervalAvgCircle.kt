package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion

@Composable
fun IntervalAvgCircle(
    avgKmh: Int,
    state: OverSpeedState,
    limit: Int?,
    modifier: Modifier = Modifier,
    diameter: Dp = 128.dp,
    animateInfinite: Boolean = true,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val targetFrac = if (limit != null && limit > 0) (avgKmh / (limit * 1.2f)).coerceIn(0f, 1f) else 0f
    val fracState = animateFloatAsState(
        targetValue = targetFrac,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.GaugeSpring),
        label = "intervalAvgFrac",
    )
    val over = state == OverSpeedState.OVER || state == OverSpeedState.SEVERE
    val overState = animateFloatAsState(
        targetValue = if (over) 1f else 0f,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec),
        label = "intervalAvgOver",
    )
    val pulseState = rememberSeverePulseAlpha(
        active = state == OverSpeedState.SEVERE && animateInfinite,
        label = "avgSevere",
    )
    val numColor by animateColorAsState(
        targetValue = if (over) colors.red else colors.text,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
        label = "intervalAvgNumColor",
    )
    val track = colors.gaugeTrack
    val accent = colors.accent
    val red = colors.red
    val density = LocalDensity.current
    val numSize = with(density) { (diameter * 0.30f).toSp() }
    val labelSize = with(density) { (diameter * 0.088f).coerceAtLeast(11.dp).toSp() }

    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = diameter.toPx() * 0.0667f
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke),
            )
            val frac = fracState.value
            if (frac > 0.001f) {
                val ringColor = lerp(accent, red, overState.value)
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * frac,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    alpha = pulseState.value,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = avgKmh.toString(),
                color = numColor,
                style = SlmTypeTokens.heroNumber(numSize, FontWeight.Light),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    alpha = pulseState.value
                },
            )
            Text(
                text = "区间平均",
                color = colors.muted,
                style = SlmTypography.labelSmall.copy(
                    fontSize = labelSize,
                    lineHeight = labelSize,
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
