package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion

@Composable
fun StatusBadge(
    state: OverSpeedState,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    pulseAlpha: State<Float>? = null,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val visible = state == OverSpeedState.OVER || state == OverSpeedState.SEVERE
    var lastState by remember { mutableStateOf(OverSpeedState.OVER) }
    SideEffect {
        if (visible) lastState = state
    }
    val displayState = if (visible) state else lastState
    val effectivePulse = pulseAlpha ?: rememberSeverePulseAlpha(
        active = state == OverSpeedState.SEVERE,
        label = "badgeSevere",
    )
    val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
    val enterScale = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring)
    val exitScale = SlmMotion.motionOrSnap(reducedMotion, tween<Float>(140))

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(enterFade) + scaleIn(enterScale, initialScale = 0.92f),
        exit = fadeOut(exitFade) + scaleOut(exitScale, targetScale = 0.94f),
    ) {
        val isSevere = displayState == OverSpeedState.SEVERE
        val colorSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)
        val bg by animateColorAsState(
            targetValue = if (isSevere) colors.red else colors.redDim,
            animationSpec = colorSpec,
            label = "statusBadgeBg",
        )
        val fg by animateColorAsState(
            targetValue = if (isSevere) Color.White else colors.red,
            animationSpec = colorSpec,
            label = "statusBadgeFg",
        )
        Box(
            modifier = Modifier
                .graphicsLayer { alpha = effectivePulse.value }
                .clip(SlmShapes.pill)
                .background(bg)
                .animateContentSize(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring()))
                .padding(
                    horizontal = if (compact) 11.dp else 15.dp,
                    vertical = if (compact) 4.dp else 6.dp,
                ),
        ) {
            AnimatedContent(
                targetState = isSevere,
                transitionSpec = {
                    fadeIn(enterFade) togetherWith fadeOut(exitFade)
                },
                label = "statusBadgeText",
            ) { severe ->
                Text(
                    text = if (severe) "超速 · 前方测速" else "超速",
                    color = fg,
                    style = SlmTypography.labelSmall.copy(
                        fontSize = if (compact) 11.sp else 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
