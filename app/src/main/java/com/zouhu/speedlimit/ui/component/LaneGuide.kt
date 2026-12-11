package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.domain.model.Lane
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.NavLane
import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.LocalSlmDarkTheme
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard

private val LaneCellShape = RoundedCornerShape(12.dp)

internal enum class SharedLaneGlyph {
    STRAIGHT, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, UTURN,
    FORK_LEFT, FORK_RIGHT, FORK_BOTH, DOUBLE_BRANCH, UTURN_COMBO,
}

internal fun resolveSharedLaneGlyph(dirs: Collection<LaneDirection>): SharedLaneGlyph {
    val set = dirs.filter { it != LaneDirection.EMPTY && !it.isSpecial }.toSet()
    if (set.isEmpty()) return SharedLaneGlyph.STRAIGHT
    if (set.size == 1) return set.first().toSingleGlyph()
    val straight = LaneDirection.STRAIGHT in set
    val left = set.any { it == LaneDirection.LEFT || it == LaneDirection.SLIGHT_LEFT }
    val right = set.any { it == LaneDirection.RIGHT || it == LaneDirection.SLIGHT_RIGHT }
    return when {
        LaneDirection.UTURN in set -> SharedLaneGlyph.UTURN_COMBO
        straight && left && right -> SharedLaneGlyph.FORK_BOTH
        straight && right -> SharedLaneGlyph.FORK_RIGHT
        straight && left -> SharedLaneGlyph.FORK_LEFT
        left && right -> SharedLaneGlyph.DOUBLE_BRANCH
        else -> set.first().toSingleGlyph()
    }
}

private fun LaneDirection.toSingleGlyph(): SharedLaneGlyph = when (this) {
    LaneDirection.LEFT -> SharedLaneGlyph.LEFT
    LaneDirection.RIGHT -> SharedLaneGlyph.RIGHT
    LaneDirection.SLIGHT_LEFT -> SharedLaneGlyph.SLIGHT_LEFT
    LaneDirection.SLIGHT_RIGHT -> SharedLaneGlyph.SLIGHT_RIGHT
    LaneDirection.UTURN -> SharedLaneGlyph.UTURN
    else -> SharedLaneGlyph.STRAIGHT
}

private fun LaneDirection.toManeuver(): NavManeuver = when (this) {
    LaneDirection.LEFT -> NavManeuver.LEFT
    LaneDirection.RIGHT -> NavManeuver.RIGHT
    LaneDirection.SLIGHT_LEFT -> NavManeuver.SLIGHT_LEFT
    LaneDirection.SLIGHT_RIGHT -> NavManeuver.SLIGHT_RIGHT
    LaneDirection.UTURN -> NavManeuver.UTURN
    else -> NavManeuver.STRAIGHT
}

/**
 * Shared maneuver arrow geometry (normalized to 0..1), preserved verbatim from NavHud's
 * refined 90-degree rounded-elbow and stem proportions.
 */
internal fun drawManeuverPath(p: Path, m: NavManeuver, w: Float, h: Float) {
    fun move(x: Float, y: Float) = p.moveTo(x * w, y * h)
    fun line(x: Float, y: Float) = p.lineTo(x * w, y * h)
    fun quad(cx: Float, cy: Float, x: Float, y: Float) = p.quadraticTo(cx * w, cy * h, x * w, y * h)
    when (m) {
        NavManeuver.ARRIVE -> {
            move(0.36f, 0.88f); line(0.36f, 0.18f)
            move(0.36f, 0.20f); line(0.74f, 0.33f); line(0.36f, 0.46f)
        }
        NavManeuver.LEFT -> {
            // Smooth 90-degree road elbow with generous stem height and open arrowhead clearance.
            move(0.68f, 0.88f); line(0.68f, 0.54f)
            quad(0.68f, 0.38f, 0.52f, 0.38f); line(0.22f, 0.38f)
            move(0.38f, 0.21f); line(0.20f, 0.38f); line(0.38f, 0.55f)
        }
        NavManeuver.RIGHT -> {
            move(0.32f, 0.88f); line(0.32f, 0.54f)
            quad(0.32f, 0.38f, 0.48f, 0.38f); line(0.78f, 0.38f)
            move(0.62f, 0.21f); line(0.80f, 0.38f); line(0.62f, 0.55f)
        }
        NavManeuver.SLIGHT_LEFT -> {
            // Vertical approach curving smoothly 45 degrees up-left.
            move(0.64f, 0.88f); line(0.64f, 0.62f)
            quad(0.64f, 0.50f, 0.54f, 0.40f); line(0.30f, 0.22f)
            move(0.31f, 0.42f); line(0.28f, 0.20f); line(0.50f, 0.21f)
        }
        NavManeuver.SLIGHT_RIGHT -> {
            move(0.36f, 0.88f); line(0.36f, 0.62f)
            quad(0.36f, 0.50f, 0.46f, 0.40f); line(0.70f, 0.22f)
            move(0.50f, 0.21f); line(0.72f, 0.20f); line(0.69f, 0.42f)
        }
        NavManeuver.UTURN -> {
            move(0.68f, 0.88f); line(0.68f, 0.44f)
            p.cubicTo(0.68f * w, 0.16f * h, 0.32f * w, 0.16f * h, 0.32f * w, 0.44f * h)
            line(0.32f, 0.66f)
            move(0.17f, 0.52f); line(0.32f, 0.69f); line(0.47f, 0.52f)
        }
        NavManeuver.ROUNDABOUT -> {
            p.addArc(
                Rect(0.22f * w, 0.22f * h, 0.78f * w, 0.78f * h),
                125f, 280f,
            )
            move(0.36f, 0.12f); line(0.60f, 0.22f); line(0.40f, 0.35f)
        }
        else -> {
            move(0.50f, 0.88f); line(0.50f, 0.20f)
            move(0.29f, 0.40f); line(0.50f, 0.18f); line(0.71f, 0.40f)
        }
    }
}

/**
 * "Straight *or* left/right" lane glyph: a clean through shaft paired with a smooth 90-degree
 * horizontal turn elbow branching off mid-shaft, matching standard road-lane markings.
 */
internal fun drawForkPath(p: Path, w: Float, h: Float, toRight: Boolean) {
    val s = if (toRight) 1f else -1f
    val trunk = if (toRight) 0.35f else 0.65f
    fun move(x: Float, y: Float) = p.moveTo(x * w, y * h)
    fun line(x: Float, y: Float) = p.lineTo(x * w, y * h)
    fun quad(cx: Float, cy: Float, x: Float, y: Float) = p.quadraticTo(cx * w, cy * h, x * w, y * h)
    // Through movement.
    move(trunk, 0.88f); line(trunk, 0.18f)
    move(trunk - 0.15f, 0.34f); line(trunk, 0.17f); line(trunk + 0.15f, 0.34f)
    // Smooth 90-degree horizontal turn arm leaving the shaft.
    val armY = 0.49f
    val tipX = if (toRight) 0.84f else 0.16f
    move(trunk, 0.66f)
    quad(trunk, armY, trunk + s * 0.18f, armY)
    line(tipX, armY)
    val wingX = tipX - s * 0.15f
    move(wingX, armY - 0.13f); line(tipX, armY); line(wingX, armY + 0.13f)
}

/** Straight + left + right: one through shaft with symmetric 90-degree left/right elbows. */
internal fun drawForkBothPath(p: Path, w: Float, h: Float) {
    fun move(x: Float, y: Float) = p.moveTo(x * w, y * h)
    fun line(x: Float, y: Float) = p.lineTo(x * w, y * h)
    fun quad(cx: Float, cy: Float, x: Float, y: Float) = p.quadraticTo(cx * w, cy * h, x * w, y * h)
    move(0.50f, 0.88f); line(0.50f, 0.18f)
    move(0.36f, 0.33f); line(0.50f, 0.17f); line(0.64f, 0.33f)

    val armY = 0.50f
    // Left 90-degree branch.
    move(0.50f, 0.66f); quad(0.50f, armY, 0.34f, armY); line(0.14f, armY)
    move(0.27f, armY - 0.12f); line(0.13f, armY); line(0.27f, armY + 0.12f)
    // Right 90-degree branch.
    move(0.50f, 0.66f); quad(0.50f, armY, 0.66f, armY); line(0.86f, armY)
    move(0.73f, armY - 0.12f); line(0.87f, armY); line(0.73f, armY + 0.12f)
}

/**
 * Left *or* right with no through movement (T-junction): one vertical stem splitting cleanly
 * via smooth 90-degree elbows into horizontal left and right arrows.
 */
internal fun drawDoubleBranchPath(p: Path, w: Float, h: Float) {
    fun move(x: Float, y: Float) = p.moveTo(x * w, y * h)
    fun line(x: Float, y: Float) = p.lineTo(x * w, y * h)
    fun quad(cx: Float, cy: Float, x: Float, y: Float) = p.quadraticTo(cx * w, cy * h, x * w, y * h)
    val armY = 0.42f
    // Shared approach stem.
    move(0.50f, 0.88f); line(0.50f, 0.56f)
    // Smooth 90-degree left arm.
    move(0.50f, 0.58f); quad(0.50f, armY, 0.34f, armY); line(0.16f, armY)
    move(0.30f, armY - 0.14f); line(0.14f, armY); line(0.30f, armY + 0.14f)
    // Smooth 90-degree right arm.
    move(0.50f, 0.58f); quad(0.50f, armY, 0.66f, armY); line(0.84f, armY)
    move(0.70f, armY - 0.14f); line(0.86f, armY); line(0.70f, armY + 0.14f)
}

/**
 * U-turn combined with another direction (most commonly U-turn + Left or U-turn + Straight):
 * shares one full-weight vertical trunk that branches cleanly into both the U-turn arch and
 * the companion movement so stroke weight and geometry stay 100% unified with every other glyph.
 */
internal fun drawUturnComboPath(
    p: Path,
    second: LaneDirection?,
    w: Float,
    h: Float,
) {
    fun move(x: Float, y: Float) = p.moveTo(x * w, y * h)
    fun line(x: Float, y: Float) = p.lineTo(x * w, y * h)
    fun quad(cx: Float, cy: Float, x: Float, y: Float) = p.quadraticTo(cx * w, cy * h, x * w, y * h)
    fun cubic(cx1: Float, cy1: Float, cx2: Float, cy2: Float, x: Float, y: Float) =
        p.cubicTo(cx1 * w, cy1 * h, cx2 * w, cy2 * h, x * w, y * h)

    when (second) {
        LaneDirection.LEFT, LaneDirection.SLIGHT_LEFT -> {
            val trunk = 0.72f
            // Shared vertical trunk rising into a smooth 90-degree left-turn arm.
            move(trunk, 0.88f); line(trunk, 0.44f)
            quad(trunk, 0.25f, 0.53f, 0.25f); line(0.18f, 0.25f)
            move(0.31f, 0.13f); line(0.16f, 0.25f); line(0.31f, 0.37f)
            // U-turn loop branching leftward off the same trunk below the left-turn arm.
            move(trunk, 0.64f)
            cubic(trunk, 0.44f, 0.34f, 0.44f, 0.34f, 0.62f)
            line(0.34f, 0.80f)
            move(0.21f, 0.68f); line(0.34f, 0.82f); line(0.47f, 0.68f)
        }
        LaneDirection.RIGHT, LaneDirection.SLIGHT_RIGHT -> {
            val trunk = 0.54f
            // Shared trunk branching right into a 90-degree right-turn arm.
            move(trunk, 0.88f); line(trunk, 0.48f)
            quad(trunk, 0.32f, 0.70f, 0.32f); line(0.86f, 0.32f)
            move(0.74f, 0.20f); line(0.88f, 0.32f); line(0.74f, 0.44f)
            // U-turn loop branching leftward from the same trunk.
            move(trunk, 0.62f)
            cubic(trunk, 0.42f, 0.22f, 0.42f, 0.22f, 0.60f)
            line(0.22f, 0.79f)
            move(0.11f, 0.67f); line(0.22f, 0.81f); line(0.33f, 0.67f)
        }
        else -> {
            // U-turn + Straight (also fallback): single straight through-trunk with left U-turn loop.
            val trunk = 0.66f
            move(trunk, 0.88f); line(trunk, 0.18f)
            move(trunk - 0.14f, 0.33f); line(trunk, 0.17f); line(trunk + 0.14f, 0.33f)
            move(trunk, 0.62f)
            cubic(trunk, 0.39f, 0.28f, 0.39f, 0.28f, 0.59f)
            line(0.28f, 0.80f)
            move(0.15f, 0.68f); line(0.28f, 0.82f); line(0.41f, 0.68f)
        }
    }
}

@Composable
fun ManeuverVectorIcon(
    maneuver: NavManeuver,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    Spacer(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val path = Path().also { drawManeuverPath(it, maneuver, w, h) }
                val stroke = Stroke(width = w * 0.125f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind {
                    drawPath(path, color, style = stroke)
                }
            },
    )
}

@Composable
private fun LaneVectorIcon(
    dirs: Collection<LaneDirection>,
    color: Color,
    size: Dp,
) {
    val glyph = resolveSharedLaneGlyph(dirs)
    val secondForUturn = if (glyph == SharedLaneGlyph.UTURN_COMBO) {
        dirs.firstOrNull { it != LaneDirection.UTURN && it != LaneDirection.EMPTY && !it.isSpecial }
    } else {
        null
    }
    Spacer(
        modifier = Modifier
            .size(size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val path = Path().also { p ->
                    when (glyph) {
                        SharedLaneGlyph.STRAIGHT -> drawManeuverPath(p, NavManeuver.STRAIGHT, w, h)
                        SharedLaneGlyph.LEFT -> drawManeuverPath(p, NavManeuver.LEFT, w, h)
                        SharedLaneGlyph.RIGHT -> drawManeuverPath(p, NavManeuver.RIGHT, w, h)
                        SharedLaneGlyph.SLIGHT_LEFT -> drawManeuverPath(p, NavManeuver.SLIGHT_LEFT, w, h)
                        SharedLaneGlyph.SLIGHT_RIGHT -> drawManeuverPath(p, NavManeuver.SLIGHT_RIGHT, w, h)
                        SharedLaneGlyph.UTURN -> drawManeuverPath(p, NavManeuver.UTURN, w, h)
                        SharedLaneGlyph.FORK_LEFT -> drawForkPath(p, w, h, toRight = false)
                        SharedLaneGlyph.FORK_RIGHT -> drawForkPath(p, w, h, toRight = true)
                        SharedLaneGlyph.FORK_BOTH -> drawForkBothPath(p, w, h)
                        SharedLaneGlyph.DOUBLE_BRANCH -> drawDoubleBranchPath(p, w, h)
                        SharedLaneGlyph.UTURN_COMBO -> drawUturnComboPath(p, secondForUturn, w, h)
                    }
                }
                val stroke = Stroke(width = w * 0.105f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind {
                    drawPath(path, color, style = stroke)
                }
            },
    )
}

private data class LaneCellModel(
    val directions: Collection<LaneDirection>,
    val recommended: Boolean = false,
)

/**
 * Cruise-mode lane bar: animated entrance/exit sharing the exact same unified lane cell
 * and 90-degree vector renderer used during active navigation.
 */
@Composable
fun LaneGuide(
    lanes: List<Lane>,
    visible: Boolean,
    modifier: Modifier = Modifier,
    cellHeight: Dp = 54.dp,
    cellMinWidth: Dp = 46.dp,
) {
    val reducedMotion = rememberReducedMotion()
    val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
    val enterScale = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring)
    val enterSlide = SlmMotion.motionOrSnap<IntOffset>(reducedMotion, SlmMotion.snappySpring())
    val exitScale = SlmMotion.motionOrSnap(reducedMotion, tween<Float>(140))

    AnimatedVisibility(
        visible = visible && lanes.isNotEmpty(),
        modifier = modifier,
        enter = fadeIn(enterFade) +
            scaleIn(enterScale, initialScale = 0.94f) +
            slideInVertically(enterSlide) { it / 3 },
        exit = fadeOut(exitFade) +
            scaleOut(exitScale, targetScale = 0.96f),
    ) {
        UnifiedLaneRow(
            items = lanes.map { LaneCellModel(directions = it.directions, recommended = false) },
            cellHeight = cellHeight,
            cellMinWidth = cellMinWidth,
        )
    }
}

/**
 * Navigation-mode lane row with SDK-recommended lane highlight, backed by the same
 * unified renderer as cruise `LaneGuide`.
 *
 * When [embedded] is true (inside the unified top navigation card), recommended lanes render
 * as high-contrast solid accent pills with crisp white arrows and non-recommended lanes sit
 * cleanly on the card's embedded tray without separate floating card shadows.
 */
@Composable
fun NavLaneGuideRow(
    lanes: List<NavLane>,
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
    cellHeight: Dp = if (embedded) 46.dp else 54.dp,
    cellMinWidth: Dp = if (embedded) 44.dp else 46.dp,
) {
    UnifiedLaneRow(
        items = lanes.map { LaneCellModel(directions = it.directions, recommended = it.recommended) },
        cellHeight = cellHeight,
        cellMinWidth = cellMinWidth,
        embedded = embedded,
        modifier = modifier,
    )
}

@Composable
private fun UnifiedLaneRow(
    items: List<LaneCellModel>,
    cellHeight: Dp,
    cellMinWidth: Dp,
    embedded: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val hasRecommended = items.any { it.recommended }
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .semantics { contentDescription = "车道指引" },
        horizontalArrangement = Arrangement.spacedBy(if (embedded) 7.dp else SlmSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            UnifiedLaneCell(
                item = item,
                hasRecommended = hasRecommended,
                cellHeight = cellHeight,
                cellMinWidth = cellMinWidth,
                embedded = embedded,
            )
        }
    }
}

@Composable
private fun UnifiedLaneCell(
    item: LaneCellModel,
    hasRecommended: Boolean,
    cellHeight: Dp,
    cellMinWidth: Dp,
    embedded: Boolean = false,
) {
    val colors = LocalSlmColors.current
    val isDark = LocalSlmDarkTheme.current
    val activeDirs = item.directions.filter { it != LaneDirection.EMPTY }
    // EMPTY lanes occupy geometric spacing without drawing a hollow bordered box.
    if (activeDirs.isEmpty()) {
        Spacer(Modifier.size(width = cellMinWidth, height = cellHeight))
        return
    }
    val tint = when {
        embedded && item.recommended -> Color.White
        item.recommended -> colors.accent
        hasRecommended -> colors.text.copy(alpha = if (isDark) 0.44f else 0.34f)
        else -> colors.text
    }
    val cellModifier = when {
        embedded && item.recommended -> Modifier
            .widthIn(min = cellMinWidth)
            .height(cellHeight)
            .clip(LaneCellShape)
            .background(colors.accent)
        embedded -> Modifier
            .widthIn(min = cellMinWidth)
            .height(cellHeight)
            .clip(LaneCellShape)
        item.recommended -> Modifier
            .widthIn(min = cellMinWidth)
            .height(cellHeight)
            .clip(LaneCellShape)
            .background(colors.accentDim)
            .border(0.5.dp, colors.accent, LaneCellShape)
        else -> Modifier
            .widthIn(min = cellMinWidth)
            .height(cellHeight)
            .slmFloatingCard(
                shape = LaneCellShape,
                strongBorder = true,
                elevation = 6.dp,
            )
    }
    val special = activeDirs.firstOrNull { it.isSpecial }
    val arrowDirs = activeDirs.filter { !it.isSpecial }
    val iconSize = (cellHeight * if (embedded) 0.62f else 0.59f).coerceAtLeast(24.dp)

    Box(
        modifier = cellModifier
            // Recommended-lane state was conveyed by colour alone; this is its only
            // non-colour channel. Pure semantics, no visual change.
            .semantics {
                contentDescription = if (item.recommended) "推荐车道" else "车道"
                selected = item.recommended
            },
        contentAlignment = Alignment.Center,
    ) {
        if (arrowDirs.isNotEmpty()) {
            LaneVectorIcon(dirs = arrowDirs, color = tint, size = iconSize)
        } else if (special != null) {
            val label = when (special) {
                LaneDirection.BUS -> "公"
                LaneDirection.VARIABLE -> "变"
                LaneDirection.HOV -> "H"
                LaneDirection.TIDAL -> "潮"
                else -> ""
            }
            Text(
                text = label,
                color = tint,
                style = SlmTypography.labelLarge,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
