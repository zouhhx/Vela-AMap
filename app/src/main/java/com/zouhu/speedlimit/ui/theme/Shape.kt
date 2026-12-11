package com.zouhu.speedlimit.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Unified corner radius system built around Apple concentric radii:
 * `outerRadius = innerRadius + gap`.
 *
 * Examples:
 * - Settings card: `20dp` outer -> `10dp` pad -> `10dp` segment track -> `3dp` pad -> `7dp` thumb
 * - Nav EtaStrip:  `24dp` outer -> `10dp` pad -> `14dp` action button
 */
object SlmRadius {
    val xs: Dp = 7.dp
    val sm: Dp = 10.dp
    val md: Dp = 14.dp
    val lg: Dp = 20.dp
    val card: Dp = 24.dp
    val pill: Dp = 999.dp

    fun concentric(inner: Dp, gap: Dp): Dp = inner + gap

    fun concentricShape(inner: Dp, gap: Dp): RoundedCornerShape =
        RoundedCornerShape(concentric(inner, gap))
}

object SlmShapes {
    val xs: RoundedCornerShape = RoundedCornerShape(SlmRadius.xs)
    val sm: RoundedCornerShape = RoundedCornerShape(SlmRadius.sm)
    val md: RoundedCornerShape = RoundedCornerShape(SlmRadius.md)
    val lg: RoundedCornerShape = RoundedCornerShape(SlmRadius.lg)
    val card: RoundedCornerShape = RoundedCornerShape(SlmRadius.card)
    val pill: RoundedCornerShape = RoundedCornerShape(SlmRadius.pill)
}

/**
 * Standard elevated floating surface for map chrome, HUD cards, and alert capsules.
 *
 * Strictly uses high-opacity solid/near-solid `surface` (96%–100%, never fake unblurred glass),
 * a 0.5dp theme-adaptive hairline border, and a restrained ambient shadow (`alpha <= 10%`).
 */
@Composable
fun Modifier.slmFloatingCard(
    shape: Shape = SlmShapes.lg,
    strongBorder: Boolean = false,
    surfaceAlpha: Float = 0.98f,
    elevation: Dp = 10.dp,
): Modifier {
    val colors = LocalSlmColors.current
    val isDark = LocalSlmDarkTheme.current
    val clampedAlpha = surfaceAlpha.coerceIn(0.96f, 1f)
    val borderColor = if (strongBorder) colors.hairlineStrong else colors.hairline
    val ambientAlpha = if (isDark) 0.10f else 0.06f
    val spotAlpha = if (isDark) 0.10f else 0.08f
    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = ambientAlpha),
            spotColor = Color.Black.copy(alpha = spotAlpha),
        )
        .clip(shape)
        .background(colors.surface.copy(alpha = clampedAlpha))
        .border(0.5.dp, borderColor, shape)
}
