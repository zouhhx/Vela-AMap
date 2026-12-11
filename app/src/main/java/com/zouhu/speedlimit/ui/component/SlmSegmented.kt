package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmRadius
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmPressable

private val ThumbShadow = Color.Black.copy(alpha = 0.10f)
private val LabelPadV = 9.dp
private val ThumbInset = 3.dp

/**
 * Apple-style segmented control: one recessed track plus a single raised thumb.
 *
 * Concentric radii follow the global decision `outer 20dp -> pad 10dp -> track 10dp ->
 * pad 3dp -> thumb 7dp` ([SlmRadius.concentric] applied twice). Selection is carried by a
 * spring-driven thumb translated purely on the graphics layer (`size.width` of the
 * `1f / count` thumb equals one slot width, avoiding `BoxWithConstraints` subcomposition
 * on first frame). Every option exposes real `Role.Tab` + `selected` semantics rather than
 * relying on colour alone.
 */
@Composable
fun SlmSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val count = options.size
    val safeIndex = selectedIndex.coerceIn(0, count - 1)
    val thumbIndexState = animateFloatAsState(
        targetValue = safeIndex.toFloat(),
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring),
        label = "slmSegmentedThumb",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(SlmShapes.sm)
            .background(colors.surface2)
            // 3dp inset completes the concentric chain: card 20dp -> pad 10dp -> track 10dp
            // -> pad 3dp -> thumb 7dp.
            .padding(ThumbInset),
    ) {
        // matchParentSize lets the thumb inherit the Row's resolved height without
        // contributing to it, so the track stays exactly as tall as its labels.
        Box(modifier = Modifier.matchParentSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(1f / count)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val dir = if (isRtl) -1f else 1f
                        translationX = dir * thumbIndexState.value * size.width
                    }
                    .shadow(1.dp, SlmShapes.xs, ambientColor = ThumbShadow, spotColor = ThumbShadow)
                    .clip(SlmShapes.xs)
                    .background(colors.surface),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, label ->
                val selected = index == safeIndex
                val textColor by animateColorAsState(
                    targetValue = if (selected) colors.text else colors.muted,
                    animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
                    label = "slmSegmentedLabel",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            this.selected = selected
                            this.role = Role.Tab
                        }
                        .slmPressable(
                            enabled = enabled,
                            pressedScale = 0.97f,
                            haptic = false,
                            role = Role.Tab,
                            onClickLabel = label,
                            onClick = { onSelect(index) },
                        )
                        .padding(vertical = LabelPadV),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = textColor,
                        style = SlmTypography.labelLarge,
                        // Keep this trio: softWrap=false means a narrow slot ellipsizes
                        // instead of wrapping, which the old Segment already relied on.
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
