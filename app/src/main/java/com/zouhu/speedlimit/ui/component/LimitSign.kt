package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion

/**
 * Ring thickness for a sign of [size], fitted to the design specs
 * (72->8dp, 46->6dp, 40->5dp, 34->4dp, 24->3dp).
 *
 * The prototype specifies a ratio that grows as the sign shrinks, so a single constant
 * made the small signs look like a different object. A linear fit keeps the ring
 * optically proportional across every size used in the app.
 */
private fun ringWidthFor(size: Dp): Dp = (size * 0.108f + 0.4.dp).coerceAtLeast(2.5.dp)

@Composable
fun LimitSign(limit: Int?, modifier: Modifier = Modifier, size: Dp = 72.dp) {
    LimitSignInternal(limit, modifier, size, enterFromScale = 0.7f)
}

/**
 * Compact sign used inside capsules and HUD cards. Enters by scaling rather than
 * stretching horizontally, so the circular face never deforms into an ellipse.
 */
@Composable
fun MiniLimitSign(limit: Int?, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    LimitSignInternal(limit, modifier, size, enterFromScale = 0.65f)
}

@Composable
private fun LimitSignInternal(
    limit: Int?,
    modifier: Modifier,
    size: Dp,
    enterFromScale: Float,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val valid = limit != null && limit > 0
    var lastLimit by remember { mutableIntStateOf(limit?.takeIf { it > 0 } ?: 0) }
    // Keep the last valid value so the exit animation still has a face to render.
    SideEffect { if (valid) lastLimit = limit!! }

    // One light pulse when the posted limit actually changes, so a value update is
    // noticeable without a persistent animation.
    var pulse by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(lastLimit) {
        if (lastLimit <= 0 || reducedMotion) return@LaunchedEffect
        pulse = 1.06f
        pulse = 1f
    }
    val pulseScale by animateFloatAsState(
        targetValue = pulse,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring),
        label = "limitSignPulse",
    )

    AnimatedVisibility(
        visible = valid,
        modifier = modifier,
        // Entry is spring-driven so an interrupted show/hide reverses with velocity;
        // exit is a short fade only, i.e. ~70% of the entry feel.
        enter = fadeIn(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)) +
            scaleIn(
                SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring),
                initialScale = enterFromScale,
            ),
        exit = fadeOut(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)) +
            scaleOut(
                SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring),
                targetScale = enterFromScale,
            ),
    ) {
        if (lastLimit > 0) {
            Box(modifier = Modifier.graphicsLayer { scaleX = pulseScale; scaleY = pulseScale }) {
                LimitSignFace(
                    value = lastLimit,
                    size = size,
                    border = ringWidthFor(size),
                    ring = colors.sign,
                    ink = colors.signInk,
                    reducedMotion = reducedMotion,
                )
            }
        }
    }
}

@Composable
private fun LimitSignFace(
    value: Int,
    size: Dp,
    border: Dp,
    ring: Color,
    ink: Color,
    reducedMotion: Boolean,
) {
    val fontSize = with(LocalDensity.current) { (size * 0.43f).toSp() }
    val flipSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring<IntOffset>())
    Box(
        modifier = Modifier
            .size(size)
            // A 1dp ambient shadow lifts the white face off the page so it reads as a
            // physical plate instead of a flat sticker.
            .shadow(
                elevation = 1.dp,
                shape = CircleShape,
                ambientColor = SignShadow,
                spotColor = SignShadow,
            )
            .clip(CircleShape)
            .background(Color.White)
            .border(border, ring, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                slideInVertically(flipSpec) { -it } togetherWith slideOutVertically(flipSpec) { it }
            },
            label = "limitSignValue",
        ) { target ->
            Text(
                text = target.toString(),
                color = ink,
                style = SlmTypeTokens.tabular.copy(
                    fontSize = fontSize,
                    lineHeight = fontSize,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val SignShadow = Color.Black.copy(alpha = 0.10f)
