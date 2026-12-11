package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmPressable

/** Apple-style switch geometry: 46x27dp track, 21dp thumb, 3dp inset. */
private val TrackWidth = 46.dp
private val TrackHeight = 27.dp
private val ThumbSize = 21.dp
private val ThumbInset = 3.dp
private val ThumbShadow = Color.Black.copy(alpha = 0.10f)

/**
 * Self-drawn Apple-style switch replacing the Material 3 `Switch`.
 *
 * The thumb travels on [SlmMotion.SnappySpring] so a mid-flight toggle reverses smoothly
 * instead of restarting from rest, and both track and thumb colours crossfade through
 * [SlmMotion.ThemeColorSpec]. The control keeps a 44dp-tall hit area so the compact 27dp
 * visual track never shrinks the touch target below the HIG minimum.
 */
@Composable
fun SlmSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClickLabel: String? = null,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()

    val trackColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.surface3
            checked -> colors.accent
            else -> colors.surface3
        },
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
        label = "slmSwitchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) TrackWidth - ThumbSize - ThumbInset * 2 else 0.dp,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring()),
        label = "slmSwitchThumb",
    )

    Box(
        modifier = modifier
            .size(width = TrackWidth, height = SlmSpace.touchMin)
            .semantics { stateDescription = if (checked) "开" else "关" }
            .slmPressable(
                enabled = enabled,
                pressedScale = 0.94f,
                role = Role.Switch,
                onClickLabel = onClickLabel,
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(TrackWidth, TrackHeight)
                .clip(CircleShape)
                .background(trackColor)
                .border(0.5.dp, colors.hairline, CircleShape)
                .padding(horizontal = ThumbInset),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                    .size(ThumbSize)
                    .shadow(1.dp, CircleShape, ambientColor = ThumbShadow, spotColor = ThumbShadow)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}
