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
internal const val LANE_STROKE_RATIO = 0.105f
internal const val CRUISE_LANE_ICON_RATIO = 0.64f
internal const val EMBEDDED_LANE_ICON_RATIO = 0.62f
private const val FORK_BOTH_ASPECT_RATIO = 1.28f
private val FORK_BOTH_CELL_HORIZONTAL_INSET = 14.dp

internal enum class SharedLaneGlyph {
    STRAIGHT, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, UTURN,
    FORK_LEFT, FORK_RIGHT, FORK_BOTH, DOUBLE_BRANCH, UTURN_COMBO,
}

internal enum class LaneBranch { STRAIGHT, LEFT, RIGHT, UTURN }

private fun LaneDirection.toLaneBranch(): LaneBranch? = when (this) {
    LaneDirection.STRAIGHT -> LaneBranch.STRAIGHT
    LaneDirection.LEFT, LaneDirection.SLIGHT_LEFT -> LaneBranch.LEFT
    LaneDirection.RIGHT, LaneDirection.SLIGHT_RIGHT -> LaneBranch.RIGHT
    LaneDirection.UTURN -> LaneBranch.UTURN
    else -> null
}

/**
 * Resolve which sub-branches of a compound lane should be highlighted in bright foreground color
 * while the remaining non-recommended branches stay dimmed.
 *
 * Returns `null` when the entire glyph should render uniformly (single-direction lane,
 * non-recommended lane, empty/unmatched [recommendedDirections], or all visible branches active).
 */
internal fun resolveHighlightedLaneBranches(
    glyph: SharedLaneGlyph,
    dirs: Collection<LaneDirection>,
    recommendedDirections: Collection<LaneDirection>,
    recommended: Boolean,
): Set<LaneBranch>? {
    if (!recommended || recommendedDirections.isEmpty()) return null
    val visibleBranches: Set<LaneBranch> = when (glyph) {
        SharedLaneGlyph.FORK_LEFT -> setOf(LaneBranch.STRAIGHT, LaneBranch.LEFT)
        SharedLaneGlyph.FORK_RIGHT -> setOf(LaneBranch.STRAIGHT, LaneBranch.RIGHT)
        SharedLaneGlyph.FORK_BOTH -> setOf(LaneBranch.STRAIGHT, LaneBranch.LEFT, LaneBranch.RIGHT)
        SharedLaneGlyph.DOUBLE_BRANCH -> setOf(LaneBranch.LEFT, LaneBranch.RIGHT)
        SharedLaneGlyph.UTURN_COMBO -> {
            val second = dirs.firstOrNull {
                it != LaneDirection.UTURN && it != LaneDirection.EMPTY && !it.isSpecial
            }
            val secondBranch = when (second) {
                LaneDirection.LEFT, LaneDirection.SLIGHT_LEFT -> LaneBranch.LEFT
                LaneDirection.RIGHT, LaneDirection.SLIGHT_RIGHT -> LaneBranch.RIGHT
                else -> LaneBranch.STRAIGHT
            }
            setOf(LaneBranch.UTURN, secondBranch)
        }
        else -> return null
    }
    val highlighted = recommendedDirections
        .mapNotNull { it.toLaneBranch() }
        .filterTo(LinkedHashSet()) { it in visibleBranches }
    if (highlighted.isEmpty() || highlighted.size >= visibleBranches.size) return null
    return highlighted
}

internal fun laneGlyphAspectRatio(glyph: SharedLaneGlyph): Float =
    if (glyph == SharedLaneGlyph.FORK_BOTH) FORK_BOTH_ASPECT_RATIO else 1f

internal fun laneCellMinWidthFor(
    glyph: SharedLaneGlyph?,
    baseMinWidth: Dp,
    iconHeight: Dp,
): Dp {
    if (glyph != SharedLaneGlyph.FORK_BOTH) return baseMinWidth
    val iconWidth = iconHeight * laneGlyphAspectRatio(glyph)
    return maxOf(baseMinWidth, iconWidth + FORK_BOTH_CELL_HORIZONTAL_INSET)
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
internal fun drawForkPath(
    p: Path,
    w: Float,
    h: Float,
    toRight: Boolean,
    branches: Set<LaneBranch>? = null,
) {
    val s = if (toRight) 1f else -1f
    val trunk = if (toRight) 0.35f else 0.65f
    val turnBranch = if (toRight) LaneBranch.RIGHT else LaneBranch.LEFT
    val drawStraight = branches == null || LaneBranch.STRAIGHT in branches
    val drawTurn = branches == null || turnBranch in branches
    fun move(x: Float, y: Float) = p.moveTo(x * w, y * h)
    fun line(x: Float, y: Float) = p.lineTo(x * w, y * h)
    fun quad(cx: Float, cy: Float, x: Float, y: Float) = p.quadraticTo(cx * w, cy * h, x * w, y * h)
    // Through movement.
    if (drawStraight) {
        move(trunk, 0.88f); line(trunk, 0.18f)
        move(trunk - 0.15f, 0.34f); line(trunk, 0.17f); line(trunk + 0.15f, 0.34f)
    }
    // Smooth 90-degree horizontal turn arm leaving the shaft (includes shared lower stem when solo).
    if (drawTurn) {
        val armY = 0.49f
        val tipX = if (toRight) 0.84f else 0.16f
        if (drawStraight) {
            move(trunk, 0.66f)
        } else {
            move(trunk, 0.88f); line(trunk, 0.66f)
        }
        quad(trunk, armY, trunk + s * 0.18f, armY)
        line(tipX, armY)
        val wingX = tipX - s * 0.15f
        move(wingX, armY - 0.13f); line(tipX, armY); line(wingX, armY + 0.13f)
    }
}

/**
 * Straight + left + right: one through shaft with symmetric 90-degree left/right elbows.
 * Drawn on a slightly wider canvas (`1.28:1`) with lower side branches (`armY = 0.57`) so the
 * top straight arrowhead and both side arrowheads keep generous daylight and match the horizontal
 * branch reach of `drawForkPath` without changing stroke thickness.
 */
internal fun drawForkBothPath(
    p: Path,
    w: Float,
    h: Float,
    branches: Set<LaneBranch>? = null,
) {
    val drawStraight = branches == null || LaneBranch.STRAIGHT in branches
    val drawLeft = branches == null || LaneBranch.LEFT in branches
    val drawRight = branches == null || LaneBranch.RIGHT in branches
    fun move(x: Float, y: Float) = p.moveTo(x * w, y * h)
    fun line(x: Float, y: Float) = p.lineTo(x * w, y * h)
    fun quad(cx: Float, cy: Float, x: Float, y: Float) = p.quadraticTo(cx * w, cy * h, x * w, y * h)
    // Through movement.
    if (drawStraight) {
        move(0.50f, 0.89f); line(0.50f, 0.15f)
        move(0.385f, 0.29f); line(0.50f, 0.14f); line(0.615f, 0.29f)
    }

    val armY = 0.57f
    var stemDrawn = drawStraight
    // Left 90-degree branch.
    if (drawLeft) {
        if (stemDrawn) {
            move(0.50f, 0.72f)
        } else {
            move(0.50f, 0.89f); line(0.50f, 0.72f)
            stemDrawn = true
        }
        quad(0.50f, armY, 0.385f, armY); line(0.11f, armY)
        move(0.215f, armY - 0.13f); line(0.10f, armY); line(0.215f, armY + 0.13f)
    }
    // Right 90-degree branch.
    if (drawRight) {
        if (stemDrawn) {
            move(0.50f, 0.72f)
        } else {
            move(0.50f, 0.89f); line(0.50f, 0.72f)
        }
        quad(0.50f, armY, 0.615f, armY); line(0.89f, armY)
        move(0.785f, armY - 0.13f); line(0.90f, armY); line(0.785f, armY + 0.13f)
    }
}

/**
 * Left *or* right with no through movement (T-junction): one vertical stem splitting cleanly
 * via smooth 90-degree elbows into horizontal left and right arrows.
 */
internal fun drawDoubleBranchPath(
    p: Path,
    w: Float,
    h: Float,
    branches: Set<LaneBranch>? = null,
) {
    val drawLeft = branches == null || LaneBranch.LEFT in branches
    val drawRight = branches == null || LaneBranch.RIGHT in branches
    fun move(x: Float, y: Float) = p.moveTo(x * w, y * h)
    fun line(x: Float, y: Float) = p.lineTo(x * w, y * h)
    fun quad(cx: Float, cy: Float, x: Float, y: Float) = p.quadraticTo(cx * w, cy * h, x * w, y * h)
    val armY = 0.42f
    // Shared approach stem.
    if (drawLeft || drawRight) {
        move(0.50f, 0.88f); line(0.50f, 0.56f)
    }
    // Smooth 90-degree left arm.
    if (drawLeft) {
        move(0.50f, 0.58f); quad(0.50f, armY, 0.34f, armY); line(0.16f, armY)
        move(0.30f, armY - 0.14f); line(0.14f, armY); line(0.30f, armY + 0.14f)
    }
    // Smooth 90-degree right arm.
    if (drawRight) {
        move(0.50f, 0.58f); quad(0.50f, armY, 0.66f, armY); line(0.84f, armY)
        move(0.70f, armY - 0.14f); line(0.86f, armY); line(0.70f, armY + 0.14f)
    }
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
    branches: Set<LaneBranch>? = null,
) {
    fun move(x: Float, y: Float) = p.moveTo(x * w, y * h)
    fun line(x: Float, y: Float) = p.lineTo(x * w, y * h)
    fun quad(cx: Float, cy: Float, x: Float, y: Float) = p.quadraticTo(cx * w, cy * h, x * w, y * h)
    fun cubic(cx1: Float, cy1: Float, cx2: Float, cy2: Float, x: Float, y: Float) =
        p.cubicTo(cx1 * w, cy1 * h, cx2 * w, cy2 * h, x * w, y * h)

    val drawUturn = branches == null || LaneBranch.UTURN in branches
    when (second) {
        LaneDirection.LEFT, LaneDirection.SLIGHT_LEFT -> {
            val drawCompanion = branches == null || LaneBranch.LEFT in branches
            val trunk = 0.72f
            // Shared vertical trunk rising into a smooth 90-degree left-turn arm.
            if (drawCompanion) {
                move(trunk, 0.88f); line(trunk, 0.44f)
                quad(trunk, 0.25f, 0.53f, 0.25f); line(0.18f, 0.25f)
                move(0.31f, 0.13f); line(0.16f, 0.25f); line(0.31f, 0.37f)
            }
            // U-turn loop branching leftward off the same trunk below the left-turn arm.
            if (drawUturn) {
                if (drawCompanion) {
                    move(trunk, 0.64f)
                } else {
                    move(trunk, 0.88f); line(trunk, 0.64f)
                }
                cubic(trunk, 0.44f, 0.34f, 0.44f, 0.34f, 0.62f)
                line(0.34f, 0.80f)
                move(0.21f, 0.68f); line(0.34f, 0.82f); line(0.47f, 0.68f)
            }
        }
        LaneDirection.RIGHT, LaneDirection.SLIGHT_RIGHT -> {
            val drawCompanion = branches == null || LaneBranch.RIGHT in branches
            val trunk = 0.54f
            // Shared trunk branching right into a 90-degree right-turn arm.
            if (drawCompanion) {
                move(trunk, 0.88f); line(trunk, 0.48f)
                quad(trunk, 0.32f, 0.70f, 0.32f); line(0.86f, 0.32f)
                move(0.74f, 0.20f); line(0.88f, 0.32f); line(0.74f, 0.44f)
            }
            // U-turn loop branching leftward from the same trunk.
            if (drawUturn) {
                if (drawCompanion) {
                    move(trunk, 0.62f)
                } else {
                    move(trunk, 0.88f); line(trunk, 0.62f)
                }
                cubic(trunk, 0.42f, 0.22f, 0.42f, 0.22f, 0.60f)
                line(0.22f, 0.79f)
                move(0.11f, 0.67f); line(0.22f, 0.81f); line(0.33f, 0.67f)
            }
        }
        else -> {
            // U-turn + Straight (also fallback): single straight through-trunk with left U-turn loop.
            val drawCompanion = branches == null || LaneBranch.STRAIGHT in branches
            val trunk = 0.66f
            if (drawCompanion) {
                move(trunk, 0.88f); line(trunk, 0.18f)
                move(trunk - 0.14f, 0.33f); line(trunk, 0.17f); line(trunk + 0.14f, 0.33f)
            }
            if (drawUturn) {
                if (drawCompanion) {
                    move(trunk, 0.62f)
                } else {
                    move(trunk, 0.88f); line(trunk, 0.62f)
                }
                cubic(trunk, 0.39f, 0.28f, 0.39f, 0.28f, 0.59f)
                line(0.28f, 0.80f)
                move(0.15f, 0.68f); line(0.28f, 0.82f); line(0.41f, 0.68f)
            }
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
    glyph: SharedLaneGlyph = resolveSharedLaneGlyph(dirs),
    highlightedBranches: Set<LaneBranch>? = null,
    dimmedColor: Color = color.copy(alpha = 0.36f),
) {
    val iconWidth = size * laneGlyphAspectRatio(glyph)
    val secondForUturn = if (glyph == SharedLaneGlyph.UTURN_COMBO) {
        dirs.firstOrNull { it != LaneDirection.UTURN && it != LaneDirection.EMPTY && !it.isSpecial }
    } else {
        null
    }
    Spacer(
        modifier = Modifier
            .size(width = iconWidth, height = size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val basePath = Path().also { p ->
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
                val highlightPath = highlightedBranches?.let { branches ->
                    Path().also { p ->
                        when (glyph) {
                            SharedLaneGlyph.FORK_LEFT -> drawForkPath(p, w, h, toRight = false, branches = branches)
                            SharedLaneGlyph.FORK_RIGHT -> drawForkPath(p, w, h, toRight = true, branches = branches)
                            SharedLaneGlyph.FORK_BOTH -> drawForkBothPath(p, w, h, branches = branches)
                            SharedLaneGlyph.DOUBLE_BRANCH -> drawDoubleBranchPath(p, w, h, branches = branches)
                            SharedLaneGlyph.UTURN_COMBO -> drawUturnComboPath(p, secondForUturn, w, h, branches = branches)
                            else -> Unit
                        }
                    }
                }
                // Anchor stroke width to icon height so wider 3-way glyphs keep the exact same
                // physical stroke weight as every square lane glyph.
                val stroke = Stroke(width = h * LANE_STROKE_RATIO, cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind {
                    if (highlightPath != null) {
                        drawPath(basePath, dimmedColor, style = stroke)
                        drawPath(highlightPath, color, style = stroke)
                    } else {
                        drawPath(basePath, color, style = stroke)
                    }
                }
            },
    )
}

private data class LaneCellModel(
    val directions: Collection<LaneDirection>,
    val recommended: Boolean = false,
    val recommendedDirections: Collection<LaneDirection> = emptyList(),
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
        items = lanes.map {
            LaneCellModel(
                directions = it.directions,
                recommended = it.recommended,
                recommendedDirections = it.recommendedDirections,
            )
        },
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
    val special = activeDirs.firstOrNull { it.isSpecial }
    val arrowDirs = activeDirs.filter { !it.isSpecial }
    val iconSize = (cellHeight * if (embedded) EMBEDDED_LANE_ICON_RATIO else CRUISE_LANE_ICON_RATIO)
        .coerceAtLeast(24.dp)
    val glyph = if (arrowDirs.isNotEmpty()) resolveSharedLaneGlyph(arrowDirs) else null
    val resolvedMinWidth = laneCellMinWidthFor(
        glyph = glyph,
        baseMinWidth = cellMinWidth,
        iconHeight = iconSize,
    )
    val cellModifier = when {
        embedded && item.recommended -> Modifier
            .widthIn(min = resolvedMinWidth)
            .height(cellHeight)
            .clip(LaneCellShape)
            .background(colors.accent)
        embedded -> Modifier
            .widthIn(min = resolvedMinWidth)
            .height(cellHeight)
            .clip(LaneCellShape)
        item.recommended -> Modifier
            .widthIn(min = resolvedMinWidth)
            .height(cellHeight)
            .clip(LaneCellShape)
            .background(colors.accentDim)
            .border(0.5.dp, colors.accent, LaneCellShape)
        else -> Modifier
            .widthIn(min = resolvedMinWidth)
            .height(cellHeight)
            .slmFloatingCard(
                shape = LaneCellShape,
                strongBorder = true,
                elevation = 6.dp,
            )
    }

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
        if (arrowDirs.isNotEmpty() && glyph != null) {
            val highlightedBranches = resolveHighlightedLaneBranches(
                glyph = glyph,
                dirs = arrowDirs,
                recommendedDirections = item.recommendedDirections,
                recommended = item.recommended,
            )
            val dimmedTint = if (embedded && item.recommended) {
                Color.White.copy(alpha = 0.36f)
            } else {
                tint.copy(alpha = 0.32f)
            }
            LaneVectorIcon(
                dirs = arrowDirs,
                color = tint,
                size = iconSize,
                glyph = glyph,
                highlightedBranches = highlightedBranches,
                dimmedColor = dimmedTint,
            )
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
