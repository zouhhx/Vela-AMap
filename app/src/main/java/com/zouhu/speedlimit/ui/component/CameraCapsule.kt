package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion

@Composable
fun CameraCapsule(
    visible: Boolean,
    cameraType: CameraType,
    distText: String,
    label: String,
    limit: Int?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    spacious: Boolean = false,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val gap = when {
        compact -> 9.dp
        spacious -> 13.dp
        else -> 12.dp
    }
    val signSize = when {
        compact -> 32.dp
        spacious -> 44.dp
        else -> 40.dp
    }
    val iconSize = when {
        compact -> 18.dp
        spacious -> 24.dp
        else -> 22.dp
    }
    val fontSize = when {
        compact -> 12.5.sp
        spacious -> 16.sp
        else -> 14.sp
    }
    val hasValidLimit = limit != null && limit > 0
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
            slideInVertically(enterSlide) { it / 3 },
        exit = fadeOut(exitFade) +
            scaleOut(exitScale, targetScale = 0.96f),
    ) {
        Row(
            modifier = Modifier
                .padding(top = if (compact) 10.dp else 12.dp)
                .clip(SlmShapes.pill)
                .background(colors.surface)
                .border(0.5.dp, colors.hairlineStrong, SlmShapes.pill)
                .animateContentSize(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring()))
                .padding(
                    start = when {
                        compact -> 7.dp
                        spacious -> 11.dp
                        else -> 10.dp
                    },
                    end = when {
                        compact -> 15.dp
                        spacious -> 22.dp
                        else -> 20.dp
                    },
                    top = when {
                        compact -> 6.dp
                        spacious -> 10.dp
                        else -> 9.dp
                    },
                    bottom = when {
                        compact -> 6.dp
                        spacious -> 10.dp
                        else -> 9.dp
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniLimitSign(limit, size = signSize)
            if (hasValidLimit) {
                Spacer(Modifier.width(gap))
            }
            CamIcon(cameraType, colors.red, Modifier.size(iconSize))
            Spacer(Modifier.width(gap))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = colors.text, fontWeight = FontWeight.Bold)) { append(distText) }
                    withStyle(SpanStyle(color = colors.muted)) { append(" 后 · $label") }
                },
                style = SlmTypeTokens.tabular.copy(fontSize = fontSize),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
fun CamIcon(type: CameraType, color: Color, modifier: Modifier = Modifier) {
    // Pure semantics: the glyph previously had no non-visual channel.
    val label = when (type) {
        CameraType.INTERVAL -> "区间测速"
        CameraType.MOBILE -> "移动测速"
        else -> "电子眼"
    }
    Canvas(modifier.semantics { contentDescription = label }) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        fun pt(x: Number, y: Number) = Offset(x.toFloat() * sx, y.toFloat() * sy)
        fun Path.m(x: Number, y: Number) { moveTo(x.toFloat() * sx, y.toFloat() * sy) }
        fun Path.l(x: Number, y: Number) { lineTo(x.toFloat() * sx, y.toFloat() * sy) }
        val sw = 1.8f * sx
        val stroke = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (type == CameraType.INTERVAL) {
            drawCircle(color, radius = 8f * sx, center = pt(12, 13), style = stroke)
            val hand = Path().apply { m(12, 9); l(12, 13); l(14.6f, 14.6f) }
            drawPath(hand, color, style = stroke)
            drawLine(color, pt(9.5f, 3), pt(14.5f, 3), sw, StrokeCap.Round)
            drawLine(color, pt(12, 3), pt(12, 5.5f), sw, StrokeCap.Round)
        } else {
            drawRoundRect(
                color = color,
                topLeft = pt(3, 7),
                size = Size(13f * sx, 10f * sy),
                cornerRadius = CornerRadius(2f * sx),
                style = stroke,
            )
            val lens = Path().apply { m(16, 10); l(21, 8); l(21, 16); l(16, 14); close() }
            drawPath(lens, color, style = stroke)
            drawCircle(color, radius = 2.4f * sx, center = pt(9.5f, 12), style = stroke)
        }
    }
}
