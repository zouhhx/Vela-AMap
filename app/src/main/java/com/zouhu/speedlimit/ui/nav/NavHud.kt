package com.zouhu.speedlimit.ui.nav

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.zouhu.speedlimit.domain.engine.NavAlertBanner
import com.zouhu.speedlimit.domain.engine.NavAlertState
import com.zouhu.speedlimit.domain.engine.TrafficLightResolver
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.NavEta
import com.zouhu.speedlimit.domain.model.NavLane
import com.zouhu.speedlimit.domain.model.NavTrafficLight
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.domain.model.TrafficLightInfo
import com.zouhu.speedlimit.domain.model.TrafficLightPhase
import com.zouhu.speedlimit.ui.component.CamIcon
import com.zouhu.speedlimit.ui.component.ManeuverVectorIcon
import com.zouhu.speedlimit.ui.component.MiniLimitSign
import com.zouhu.speedlimit.ui.component.NavLaneGuideRow
import com.zouhu.speedlimit.ui.component.SevereEdgeGlow
import com.zouhu.speedlimit.ui.component.SharedLaneGlyph
import com.zouhu.speedlimit.ui.component.SlmDialog
import com.zouhu.speedlimit.ui.component.TrafficLightCapsule
import com.zouhu.speedlimit.ui.component.rememberSeverePulseAlpha
import com.zouhu.speedlimit.ui.component.resolveSharedLaneGlyph
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import com.zouhu.speedlimit.ui.theme.slmPressable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Format turn distance so highway distances (e.g. 12.5 km) never overflow the turn card. */
internal fun formatNavTurnDistance(distanceM: Int): Pair<String, String> {
    val meters = distanceM.coerceAtLeast(0)
    return if (meters >= 1_000) {
        String.format(Locale.US, "%.1f", meters / 1_000.0) to " 公里"
    } else {
        meters.toString() to " 米"
    }
}

/** Format remaining duration concisely so long trips do not squeeze ETA buttons. */
internal fun formatNavEtaDuration(remainingSec: Int): String {
    val sec = remainingSec.coerceAtLeast(0)
    if (sec == 0) return "0 分钟"
    if (sec < 60) return "<1 分钟"
    val totalMin = sec / 60
    val hours = totalMin / 60
    val mins = totalMin % 60
    return when {
        hours <= 0 -> "$totalMin 分钟"
        mins == 0 -> "$hours 小时"
        else -> "$hours 小时 $mins 分钟"
    }
}

/** Format remaining route distance for the ETA strip. */
internal fun formatNavEtaDistance(distanceM: Int): String {
    val meters = distanceM.coerceAtLeast(0)
    return if (meters >= 1_000) {
        "${String.format(Locale.US, "%.1f", meters / 1_000.0)} 公里"
    } else {
        "$meters 米"
    }
}

/**
 * Pure visibility predicate for the conditional navigation recenter button:
 * hidden during normal car-follow and overview (where the bottom bar already shows "跟随"),
 * shown only after the user pans or pinches away from the car.
 */
internal fun shouldShowNavRecenter(navDetached: Boolean, fullView: Boolean): Boolean =
    navDetached && !fullView

/**
 * Which shape a lane box draws. Preserved in `com.zouhu.speedlimit.ui.nav` for unit tests
 * (`LaneGlyphTest`) and delegates directly to the unified `LaneGuide` glyph resolver.
 */
internal enum class LaneGlyph {
    STRAIGHT, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, UTURN,
    FORK_LEFT, FORK_RIGHT, FORK_BOTH, DOUBLE_BRANCH, UTURN_COMBO,
}

internal fun laneGlyphFor(dirs: List<LaneDirection>): LaneGlyph = when (resolveSharedLaneGlyph(dirs)) {
    SharedLaneGlyph.STRAIGHT -> LaneGlyph.STRAIGHT
    SharedLaneGlyph.LEFT -> LaneGlyph.LEFT
    SharedLaneGlyph.RIGHT -> LaneGlyph.RIGHT
    SharedLaneGlyph.SLIGHT_LEFT -> LaneGlyph.SLIGHT_LEFT
    SharedLaneGlyph.SLIGHT_RIGHT -> LaneGlyph.SLIGHT_RIGHT
    SharedLaneGlyph.UTURN -> LaneGlyph.UTURN
    SharedLaneGlyph.FORK_LEFT -> LaneGlyph.FORK_LEFT
    SharedLaneGlyph.FORK_RIGHT -> LaneGlyph.FORK_RIGHT
    SharedLaneGlyph.FORK_BOTH -> LaneGlyph.FORK_BOTH
    SharedLaneGlyph.DOUBLE_BRANCH -> LaneGlyph.DOUBLE_BRANCH
    SharedLaneGlyph.UTURN_COMBO -> LaneGlyph.UTURN_COMBO
}

@Composable
private fun NavAnimated(
    visible: Boolean,
    modifier: Modifier = Modifier,
    fromTop: Boolean = true,
    content: @Composable () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
    val enterScale = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring)
    val enterSlide = SlmMotion.motionOrSnap<IntOffset>(reducedMotion, SlmMotion.snappySpring())
    val exitScale = SlmMotion.motionOrSnap(reducedMotion, tween<Float>(140))

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(enterFade) +
            scaleIn(enterScale, initialScale = 0.95f) +
            slideInVertically(enterSlide) { if (fromTop) -it / 4 else it / 4 },
        exit = fadeOut(exitFade) +
            scaleOut(exitScale, targetScale = 0.96f),
    ) { content() }
}

internal enum class NavTurnRowDensity { REGULAR, COMPACT }

internal data class NavTurnRowMetrics(
    val density: NavTurnRowDensity,
    val minHeightDp: Float,
    val horizontalPaddingDp: Float,
    val verticalPaddingDp: Float,
    val iconSizeDp: Float,
    val iconToTextGapDp: Float,
    val distanceValueSp: Float,
    val distanceLineHeightSp: Float,
    val distanceUnitSp: Float,
    val unitGapDp: Float,
    val distanceToRoadGapDp: Float,
    val roadNameSp: Float,
    val roadNameLineHeightSp: Float,
)

/**
 * Shared dimensional spec for the compact unified navigation top card so turn guidance,
 * embedded lane tray, and embedded camera/interval alert strip stay vertically tight and calm.
 */
internal object NavTopCardSpec {
    const val TURN_MIN_HEIGHT_DP = 56f
    const val LANE_CELL_HEIGHT_DP = 46f
    const val LANE_VERTICAL_PADDING_DP = 5f
    const val LANE_TRAY_HEIGHT_DP = LANE_CELL_HEIGHT_DP + LANE_VERTICAL_PADDING_DP * 2f
    const val ALERT_MIN_HEIGHT_DP = 48f
    const val ALERT_HORIZONTAL_PADDING_DP = 14f
    const val ALERT_VERTICAL_PADDING_DP = 6f
    const val DIVIDER_THICKNESS_DP = 0.5f
}

/**
 * Pure adaptive sizing policy for the single-row horizontal navigation turn header.
 *
 * Always prioritizes full, unbroken readability of the distance readout while keeping row height
 * locked at [NavTopCardSpec.TURN_MIN_HEIGHT_DP] regardless of road-name length or narrow screens.
 */
internal fun resolveNavTurnRowMetrics(
    cardWidthDp: Float,
    distanceValue: String,
    distanceUnit: String,
    roadName: String,
    fontScale: Float = 1f,
): NavTurnRowMetrics {
    val safeFontScale = fontScale.coerceAtLeast(1f)
    val effectiveWidthDp = cardWidthDp.coerceAtLeast(240f) / safeFontScale
    val trimmedUnit = distanceUnit.trim()
    val trimmedRoad = roadName.trim()
    val isLongDistance = trimmedUnit.length >= 2 && distanceValue.trim().length >= 4
    val useCompact = effectiveWidthDp < 312f ||
        (effectiveWidthDp < 348f && isLongDistance && trimmedRoad.length >= 6)

    if (useCompact) {
        return NavTurnRowMetrics(
            density = NavTurnRowDensity.COMPACT,
            minHeightDp = NavTopCardSpec.TURN_MIN_HEIGHT_DP,
            horizontalPaddingDp = 12f,
            verticalPaddingDp = 9f,
            iconSizeDp = 34f,
            iconToTextGapDp = 8f,
            distanceValueSp = 28f,
            distanceLineHeightSp = 30f,
            distanceUnitSp = 13f,
            unitGapDp = 2f,
            distanceToRoadGapDp = 8f,
            roadNameSp = 15f,
            roadNameLineHeightSp = 20f,
        )
    }

    val longRoad = trimmedRoad.length >= 8
    return NavTurnRowMetrics(
        density = NavTurnRowDensity.REGULAR,
        minHeightDp = NavTopCardSpec.TURN_MIN_HEIGHT_DP,
        horizontalPaddingDp = 14f,
        verticalPaddingDp = 9f,
        iconSizeDp = 38f,
        iconToTextGapDp = 10f,
        distanceValueSp = 32f,
        distanceLineHeightSp = 34f,
        distanceUnitSp = 14f,
        unitGapDp = 2f,
        distanceToRoadGapDp = 10f,
        roadNameSp = if (longRoad) 15.5f else 17f,
        roadNameLineHeightSp = if (longRoad) 20f else 22f,
    )
}

/** Deterministic total height (dp) of the unified top card for any section combination. */
internal fun estimateNavTopCardHeightDp(
    hasTurn: Boolean,
    hasLanes: Boolean,
    hasAlert: Boolean,
): Float {
    var total = 0f
    var sections = 0
    if (hasTurn) {
        total += NavTopCardSpec.TURN_MIN_HEIGHT_DP
        sections += 1
    }
    if (hasLanes) {
        total += NavTopCardSpec.LANE_TRAY_HEIGHT_DP
        sections += 1
    }
    if (hasAlert) {
        total += NavTopCardSpec.ALERT_MIN_HEIGHT_DP
        sections += 1
    }
    if (sections > 1) {
        total += (sections - 1) * NavTopCardSpec.DIVIDER_THICKNESS_DP
    }
    return total
}

/**
 * Full-width unified top guidance card combining the flat single-row maneuver readout, the
 * embedded high-contrast lane tray, and the conditional embedded camera/interval alert strip
 * into one balanced floating surface that maximizes forward map visibility.
 */
@Composable
private fun UnifiedNavGuideCard(
    turn: NavTurn?,
    lanes: List<NavLane>,
    alertBanner: NavAlertBanner?,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val sizeSpec = SlmMotion.motionOrSnap<IntSize>(reducedMotion, SlmMotion.snappySpring())
    val fadeInSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val fadeOutSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
    val cardWidthDp = (LocalConfiguration.current.screenWidthDp - 24).coerceAtLeast(240).toFloat()
    val fontScale = LocalDensity.current.fontScale

    // Preserve last non-empty section content while collapse exit transitions play so rows
    // shrink smoothly instead of collapsing to zero height before fading out.
    var renderedTurn by remember { mutableStateOf(turn) }
    if (turn != null) renderedTurn = turn
    var renderedLanes by remember { mutableStateOf(lanes) }
    if (lanes.isNotEmpty()) renderedLanes = lanes
    var renderedBanner by remember { mutableStateOf(alertBanner) }
    if (alertBanner != null) renderedBanner = alertBanner

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true),
    ) {
        AnimatedVisibility(
            visible = turn != null,
            enter = expandVertically(sizeSpec, expandFrom = Alignment.Top) + fadeIn(fadeInSpec),
            exit = shrinkVertically(sizeSpec, shrinkTowards = Alignment.Top) + fadeOut(fadeOutSpec),
        ) {
            val activeTurn = renderedTurn
            if (activeTurn != null) {
                NavCompactTurnRow(
                    turn = activeTurn,
                    cardWidthDp = cardWidthDp,
                    fontScale = fontScale,
                )
            }
        }

        AnimatedVisibility(
            visible = lanes.isNotEmpty(),
            enter = expandVertically(sizeSpec, expandFrom = Alignment.Top) + fadeIn(fadeInSpec),
            exit = shrinkVertically(sizeSpec, shrinkTowards = Alignment.Top) + fadeOut(fadeOutSpec),
        ) {
            if (renderedLanes.isNotEmpty()) {
                Column(Modifier.fillMaxWidth()) {
                    if (turn != null) {
                        HorizontalDivider(
                            thickness = NavTopCardSpec.DIVIDER_THICKNESS_DP.dp,
                            color = colors.hairline,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surface2)
                            .padding(
                                horizontal = 12.dp,
                                vertical = NavTopCardSpec.LANE_VERTICAL_PADDING_DP.dp,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        NavLaneGuideRow(
                            lanes = renderedLanes,
                            embedded = true,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = alertBanner != null,
            enter = expandVertically(sizeSpec, expandFrom = Alignment.Top) + fadeIn(fadeInSpec),
            exit = shrinkVertically(sizeSpec, shrinkTowards = Alignment.Top) + fadeOut(fadeOutSpec),
        ) {
            val activeBanner = renderedBanner
            if (activeBanner != null) {
                Column(Modifier.fillMaxWidth()) {
                    if (turn != null || lanes.isNotEmpty()) {
                        HorizontalDivider(
                            thickness = NavTopCardSpec.DIVIDER_THICKNESS_DP.dp,
                            color = colors.hairline,
                        )
                    }
                    NavEmbeddedAlertRow(banner = activeBanner)
                }
            }
        }
    }
}

@Composable
private fun NavCompactTurnRow(
    turn: NavTurn,
    cardWidthDp: Float,
    fontScale: Float,
) {
    val colors = LocalSlmColors.current
    val (distValue, rawDistUnit) = formatNavTurnDistance(turn.distanceM)
    val distUnit = rawDistUnit.trim()
    val roadName = turn.roadName.trim()
    val metrics = resolveNavTurnRowMetrics(
        cardWidthDp = cardWidthDp,
        distanceValue = distValue,
        distanceUnit = distUnit,
        roadName = roadName,
        fontScale = fontScale,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = metrics.minHeightDp.dp)
            .padding(
                horizontal = metrics.horizontalPaddingDp.dp,
                vertical = metrics.verticalPaddingDp.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ManeuverVectorIcon(
            maneuver = turn.maneuver,
            color = colors.accent,
            size = metrics.iconSizeDp.dp,
        )
        Spacer(Modifier.width(metrics.iconToTextGapDp.dp))
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = distValue,
                color = colors.text,
                style = SlmTypeTokens.tabular.copy(
                    fontSize = metrics.distanceValueSp.sp,
                    lineHeight = metrics.distanceLineHeightSp.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.03f).em,
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.alignByBaseline(),
            )
            Spacer(Modifier.width(metrics.unitGapDp.dp))
            Text(
                text = distUnit,
                color = colors.muted,
                style = SlmTypography.bodyMedium.copy(
                    fontSize = metrics.distanceUnitSp.sp,
                    lineHeight = (metrics.distanceUnitSp + 4f).sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.alignByBaseline(),
            )
            if (roadName.isNotEmpty()) {
                Spacer(Modifier.width(metrics.distanceToRoadGapDp.dp))
                Text(
                    text = roadName,
                    color = colors.text.copy(alpha = 0.90f),
                    style = SlmTypography.titleMedium.copy(
                        fontSize = metrics.roadNameSp.sp,
                        lineHeight = metrics.roadNameLineHeightSp.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .alignByBaseline(),
                )
            }
        }
    }
}

/**
 * Embedded camera / interval alert strip kept visually intact (36dp limit sign, 20dp camera icon,
 * 15sp label, 19sp tabular distance) with tightened vertical padding (`48dp` min height).
 */
@Composable
private fun NavEmbeddedAlertRow(banner: NavAlertBanner) {
    val colors = LocalSlmColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = NavTopCardSpec.ALERT_MIN_HEIGHT_DP.dp)
            .background(colors.redDim)
            .padding(
                horizontal = NavTopCardSpec.ALERT_HORIZONTAL_PADDING_DP.dp,
                vertical = NavTopCardSpec.ALERT_VERTICAL_PADDING_DP.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (banner.limit != null && banner.limit > 0) {
            MiniLimitSign(banner.limit, size = 36.dp)
        }
        CamIcon(banner.cameraType, colors.red, Modifier.size(20.dp))
        Text(
            text = banner.label,
            color = colors.text,
            style = SlmTypography.titleMedium.copy(
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (banner.distanceText.isNotEmpty()) {
            Text(
                text = banner.distanceText,
                color = colors.red,
                style = SlmTypeTokens.tabular.copy(
                    fontSize = 19.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Shared compact width and minimum height for the left-aligned vertical metric stack. */
private val NAV_METRIC_CARD_WIDTH = 80.dp
private val NAV_METRIC_CARD_MIN_HEIGHT = 72.dp

@Composable
private fun NavRoadLimitCard(
    limit: Int,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    Box(
        modifier = modifier
            .width(NAV_METRIC_CARD_WIDTH)
            .heightIn(min = NAV_METRIC_CARD_MIN_HEIGHT)
            .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            MiniLimitSign(limit, size = 40.dp)
            Text(
                text = "限速",
                color = colors.muted,
                style = SlmTypography.labelSmall.copy(letterSpacing = 1.4.sp),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(top = 3.dp, start = 0.7.dp),
            )
        }
    }
}

@Composable
private fun NavSpeedCard(
    speedKmh: Int,
    overState: OverSpeedState,
    pulseAlpha: State<Float>,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val over = overState == OverSpeedState.OVER || overState == OverSpeedState.SEVERE
    val severe = overState == OverSpeedState.SEVERE
    val numColor by animateColorAsState(
        targetValue = if (over) colors.red else colors.text,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
        label = "navSpeedNumColor",
    )
    val severeScale = remember { Animatable(1f) }
    LaunchedEffect(severe, reducedMotion) {
        if (severe && !reducedMotion) {
            severeScale.snapTo(1.035f)
            severeScale.animateTo(1f, SlmMotion.SnappySpring)
        } else {
            severeScale.snapTo(1f)
        }
    }
    Box(
        modifier = modifier
            .width(NAV_METRIC_CARD_WIDTH)
            .heightIn(min = NAV_METRIC_CARD_MIN_HEIGHT)
            .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = speedKmh.toString(),
                color = numColor,
                style = SlmTypeTokens.heroNumber(36.sp, FontWeight.Medium),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    alpha = if (severe) pulseAlpha.value else 1f
                    val s = severeScale.value
                    scaleX = s
                    scaleY = s
                },
            )
            Text(
                text = "KM/H",
                color = colors.muted,
                style = SlmTypography.labelSmall.copy(letterSpacing = 1.4.sp),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(top = 2.dp, start = 0.7.dp),
            )
        }
    }
}

@Composable
private fun NavIntervalAvgCard(
    avgKmh: Int,
    state: OverSpeedState,
    pulseAlpha: State<Float>,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val over = state == OverSpeedState.OVER || state == OverSpeedState.SEVERE
    val severe = state == OverSpeedState.SEVERE
    val numColor by animateColorAsState(
        targetValue = if (over) colors.red else colors.text,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
        label = "navIntervalAvgColor",
    )
    val severeScale = remember { Animatable(1f) }
    LaunchedEffect(severe, reducedMotion) {
        if (severe && !reducedMotion) {
            severeScale.snapTo(1.035f)
            severeScale.animateTo(1f, SlmMotion.SnappySpring)
        } else {
            severeScale.snapTo(1f)
        }
    }
    Box(
        modifier = modifier
            .width(NAV_METRIC_CARD_WIDTH)
            .heightIn(min = NAV_METRIC_CARD_MIN_HEIGHT)
            .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = avgKmh.toString(),
                color = numColor,
                style = SlmTypeTokens.heroNumber(34.sp, FontWeight.Medium),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    alpha = if (severe) pulseAlpha.value else 1f
                    val s = severeScale.value
                    scaleX = s
                    scaleY = s
                },
            )
            Text(
                text = "均速",
                color = colors.muted,
                style = SlmTypography.labelSmall.copy(letterSpacing = 1.4.sp),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(top = 2.dp, start = 0.7.dp),
            )
        }
    }
}

@Composable
private fun NavRecenterPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val tint = colors.accent
    Row(
        modifier = modifier
            .height(46.dp)
            .slmFloatingCard(shape = SlmShapes.pill, strongBorder = true)
            .semantics { contentDescription = "回到车标跟随" }
            .slmPressable(
                role = Role.Button,
                onClickLabel = "回到车标跟随",
                onClick = onClick,
            )
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Spacer(
            modifier = Modifier
                .size(18.dp)
                .drawWithCache {
                    val r = size.minDimension / 2f
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val strokeW = 1.9.dp.toPx()
                    val stroke = Stroke(strokeW)
                    val ticks = listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f).map { (dx, dy) ->
                        Offset(c.x + dx * r * 0.62f, c.y + dy * r * 0.62f) to
                            Offset(c.x + dx * r * 0.98f, c.y + dy * r * 0.98f)
                    }
                    onDrawBehind {
                        drawCircle(color = tint, radius = r * 0.42f, center = c, style = stroke)
                        drawCircle(color = tint, radius = r * 0.12f, center = c)
                        ticks.forEach { (start, end) ->
                            drawLine(
                                color = tint,
                                start = start,
                                end = end,
                                strokeWidth = strokeW,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                },
        )
        Text(
            text = "回正",
            color = colors.text,
            style = SlmTypography.labelLarge,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun EtaStrip(
    eta: NavEta?,
    fullView: Boolean,
    onToggleFullView: () -> Unit,
    onRequestExit: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    // Keyed on the resolved Locale: once `locale` is declared in configChanges the
    // Activity is no longer recreated on a language change, so an unkeyed formatter
    // would keep the previous locale's pattern for the whole composition.
    val arrivalLocale = Locale.getDefault()
    val fmt = remember(arrivalLocale) { SimpleDateFormat("HH:mm", arrivalLocale) }
    val colorSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)
    val overviewBg by animateColorAsState(
        targetValue = if (fullView) colors.accentDim else colors.surface2,
        animationSpec = colorSpec,
        label = "etaOverviewBg",
    )
    val overviewFg by animateColorAsState(
        targetValue = if (fullView) colors.accent else colors.text,
        animationSpec = colorSpec,
        label = "etaOverviewFg",
    )
    val overviewBorder by animateColorAsState(
        targetValue = if (fullView) colors.accent else Color.Transparent,
        animationSpec = colorSpec,
        label = "etaOverviewBorder",
    )

    // Concentric radii: 24dp outer card = 10dp padding + 14dp inner action buttons.
    Row(
        Modifier
            .fillMaxWidth()
            .slmFloatingCard(shape = SlmShapes.card, strongBorder = true)
            .padding(SlmSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SlmSpace.sm),
    ) {
        Column(
            Modifier
                .weight(1f)
                .padding(start = 6.dp),
        ) {
            Text(
                text = if (eta != null) formatNavEtaDuration(eta.remainingSec) else "--",
                color = colors.text,
                style = SlmTypeTokens.tabular.copy(
                    fontSize = 21.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (eta != null) {
                    "${formatNavEtaDistance(eta.distanceM)} · ${fmt.format(Date(eta.arrivalEpoch))} 到达"
                } else {
                    ""
                },
                color = colors.muted,
                style = SlmTypeTokens.tabular.copy(
                    fontSize = 13.5.sp,
                    lineHeight = 17.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = SlmSpace.touchMin)
                    .clip(SlmShapes.md)
                    .background(overviewBg)
                    .border(0.5.dp, overviewBorder, SlmShapes.md)
                    .slmPressable(
                        onClickLabel = if (fullView) "回到跟随视角" else "查看路线总览",
                        onClick = onToggleFullView,
                    )
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (fullView) "跟随" else "总览",
                    color = overviewFg,
                    style = SlmTypography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            // Destructive styling clearly separates Exit from Overview during one-handed driving.
            Box(
                modifier = Modifier
                    .heightIn(min = SlmSpace.touchMin)
                    .clip(SlmShapes.md)
                    .background(colors.redDim)
                    .border(0.5.dp, colors.red.copy(alpha = 0.32f), SlmShapes.md)
                    .slmPressable(
                        onClickLabel = "退出导航",
                        onClick = onRequestExit,
                    )
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "退出",
                    color = colors.red,
                    style = SlmTypography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
fun NavHud(
    nav: NavUiState,
    onExit: () -> Unit,
    onToggleFullView: () -> Unit,
    navDetached: Boolean = false,
    onNavRecenter: () -> Unit = {},
    alert: NavAlertState = NavAlertState(),
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    var showExitConfirm by remember { mutableStateOf(false) }
    val validRoadLimit = alert.displayRoadLimit?.takeIf { it > 0 }
    var renderedRoadLimit by remember { mutableStateOf(validRoadLimit) }
    if (validRoadLimit != null) renderedRoadLimit = validRoadLimit
    val severePulseState = rememberSeverePulseAlpha(
        active = alert.severeAlertActive,
        label = "navSevere",
    )

    Box(modifier.fillMaxSize()) {
        NavAnimated(
            visible = nav.reroute || nav.arrived,
            fromTop = true,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 6.dp, start = 12.dp, end = 12.dp),
        ) {
            val accent = if (nav.arrived) colors.green else colors.amber
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .slmFloatingCard(shape = SlmShapes.md, strongBorder = false)
                    .border(0.5.dp, accent.copy(alpha = 0.55f), SlmShapes.md)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = if (nav.arrived) "已到达目的地" else "偏航 · 正在重新规划路线…",
                    color = accent,
                    style = SlmTypography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Unified full-width top guidance card (maneuver + embedded lane tray + alert strip).
        NavAnimated(
            visible = (nav.turn != null || nav.lanes.isNotEmpty() || alert.banner != null) &&
                !nav.reroute && !nav.arrived,
            fromTop = true,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 6.dp, start = 12.dp, end = 12.dp),
        ) {
            UnifiedNavGuideCard(
                turn = nav.turn,
                lanes = nav.lanes,
                alertBanner = alert.banner,
            )
        }

        // Bottom HUD stack measured as a single Column instead of hardcoded bottom offsets:
        // guarantees a crisp gap between the speed/recenter row and EtaStrip across all font
        // scales and densities, and keeps traffic-light capsule clear of both rows.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(14.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TrafficLightCapsule(
                    info = navTrafficLightInfo(nav.trafficLight),
                    compact = true,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(horizontalAlignment = Alignment.Start) {
                    val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
                    val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
                    val enterScale = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring)
                    val sizeSpec = SlmMotion.motionOrSnap<IntSize>(reducedMotion, SlmMotion.snappySpring())
                    val exitScale = SlmMotion.motionOrSnap(reducedMotion, tween<Float>(140))
                    val cardEnter = fadeIn(enterFade) +
                        scaleIn(enterScale, initialScale = 0.94f) +
                        expandVertically(sizeSpec, expandFrom = Alignment.Bottom)
                    val cardExit = fadeOut(exitFade) +
                        scaleOut(exitScale, targetScale = 0.95f) +
                        shrinkVertically(sizeSpec, shrinkTowards = Alignment.Bottom)

                    // Vertical left-aligned metric stack (top -> bottom):
                    // Current Road Limit -> Interval Average -> Live Speed.
                    AnimatedVisibility(
                        visible = validRoadLimit != null,
                        enter = cardEnter,
                        exit = cardExit,
                    ) {
                        val shownLimit = renderedRoadLimit
                        if (shownLimit != null) {
                            Column {
                                NavRoadLimitCard(limit = shownLimit)
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = alert.intervalAvgVisible,
                        enter = cardEnter,
                        exit = cardExit,
                    ) {
                        Column {
                            NavIntervalAvgCard(
                                avgKmh = alert.intervalAvgKmh,
                                state = alert.intervalAvgState,
                                pulseAlpha = severePulseState,
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    NavSpeedCard(
                        speedKmh = nav.speedKmh,
                        overState = alert.speedOverState,
                        pulseAlpha = severePulseState,
                    )
                }

                NavAnimated(
                    visible = shouldShowNavRecenter(navDetached, nav.fullView),
                    fromTop = false,
                ) {
                    NavRecenterPill(onClick = onNavRecenter)
                }
            }

            Spacer(Modifier.height(10.dp))
            EtaStrip(
                eta = nav.eta,
                fullView = nav.fullView,
                onToggleFullView = onToggleFullView,
                onRequestExit = {
                    if (nav.arrived) {
                        onExit()
                    } else {
                        showExitConfirm = true
                    }
                },
            )
        }

        // Full-screen severe overspeed edge glow layered above HUD margins without blocking touches.
        SevereEdgeGlow(
            active = alert.severeAlertActive,
            pulseAlpha = severePulseState,
        )
    }

    if (showExitConfirm) {
        SlmDialog(
            title = "退出导航？",
            onDismiss = { showExitConfirm = false },
            confirmLabel = "退出",
            confirmDestructive = true,
            onConfirm = {
                showExitConfirm = false
                onExit()
            },
        ) {
            Text(
                text = "将结束当前路线引导并返回地图浏览。",
                color = colors.muted,
                style = SlmTypography.bodyMedium,
            )
        }
    }
}

/**
 * Navi light -> shared capsule model.
 *
 * The timestamp must come from the reading, not from composition: keying the capsule on
 * a fresh `now` restarts the countdown whenever an unrelated HUD field changes (VA-L03).
 * `distanceM` is only the capsule's range gate here, not a displayed distance.
 */
internal fun navTrafficLightInfo(tl: NavTrafficLight?): TrafficLightInfo? {
    if (tl == null) return null
    val countdown = tl.countdownSec
    return TrafficLightInfo(
        distanceM = 0.0,
        timestampMs = tl.receivedAtMs,
        phases = listOf(
            TrafficLightPhase(
                tl.state,
                countdown ?: TrafficLightResolver.UNKNOWN_COUNTDOWN,
                (countdown ?: 60) + 1,
            ),
        ),
    )
}
