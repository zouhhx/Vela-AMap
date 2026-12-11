package com.zouhu.speedlimit.feature.accel.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zouhu.speedlimit.feature.accel.AccelAction
import com.zouhu.speedlimit.feature.accel.AccelHistoryDetail
import com.zouhu.speedlimit.feature.accel.AccelHistoryFormatter
import com.zouhu.speedlimit.feature.accel.AccelHistoryItem
import com.zouhu.speedlimit.feature.accel.AccelStatusKind
import com.zouhu.speedlimit.feature.accel.AccelUiState
import com.zouhu.speedlimit.feature.accel.AccelViewModel
import com.zouhu.speedlimit.ui.component.SlmDialog
import com.zouhu.speedlimit.ui.component.SlmTopBar
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlin.math.cos
import kotlin.math.sin

private const val GAUGE_START_ANGLE_DEG = 45f
private const val GAUGE_SWEEP_ANGLE_DEG = 270f
private const val GAUGE_TICK_60_FRAC = 0.60f

@Composable
fun AccelScreen(
    viewModel: AccelViewModel,
    onBack: () -> Unit,
    locationGranted: Boolean = true,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var showDebugPanel by rememberSaveable { mutableStateOf(false) }

    BackHandler {
        if (showHistory) {
            showHistory = false
        } else if (showDebugPanel) {
            showDebugPanel = false
        } else {
            onBack()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        AnimatedContent(
            targetState = showHistory,
            transitionSpec = {
                val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
                val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
                fadeIn(enterFade) togetherWith fadeOut(exitFade)
            },
            label = "accelMainOrHistory",
        ) { inHistory ->
            if (!inHistory) {
                AccelMeasureView(
                    viewModel = viewModel,
                    state = state,
                    locationGranted = locationGranted,
                    debugPanelOpen = showDebugPanel,
                    onToggleDebugPanel = { showDebugPanel = !showDebugPanel },
                    onBack = onBack,
                    onToggleVoice = { viewModel.setVoiceEnabled(!state.voiceEnabled) },
                    onOpenHistory = { showHistory = true },
                    onPrimaryAction = viewModel::onPrimaryAction,
                )
            } else {
                AccelHistoryView(
                    state = state,
                    onBack = { showHistory = false },
                    onToggleExpand = viewModel::toggleExpandHistory,
                    onDelete = viewModel::deleteHistoryRecord,
                    onClearAll = viewModel::clearHistory,
                )
            }
        }
    }
}

@Composable
private fun AccelMeasureView(
    viewModel: AccelViewModel,
    state: AccelUiState,
    locationGranted: Boolean,
    debugPanelOpen: Boolean,
    onToggleDebugPanel: () -> Unit,
    onBack: () -> Unit,
    onToggleVoice: () -> Unit,
    onOpenHistory: () -> Unit,
    onPrimaryAction: () -> Unit,
) {
    val canOpenHistory = state.statusKind != AccelStatusKind.RUNNING
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gaugeSize = minOf(
            if (maxWidth < 340.dp) (maxWidth - 34.dp).coerceAtLeast(220.dp) else 296.dp,
            (maxHeight * (if (debugPanelOpen) 0.34f else 0.44f)).coerceIn(200.dp, 296.dp),
        )
        Column(Modifier.fillMaxSize()) {
            SlmTopBar(
                title = "零百加速",
                onBack = onBack,
                trailing = {
                    AccelDebugTrigger(
                        active = debugPanelOpen,
                        onClick = onToggleDebugPanel,
                    )
                    VoiceIconButton(
                        enabled = state.voiceEnabled,
                        onClick = onToggleVoice,
                    )
                    Spacer(Modifier.width(2.dp))
                    HistoryIconButton(
                        hasRecords = state.history.isNotEmpty(),
                        enabled = canOpenHistory,
                        onClick = onOpenHistory,
                    )
                },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = SlmSpace.screenH),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                AccelGauge(
                    state = state,
                    locationGranted = locationGranted || debugPanelOpen,
                    diameter = gaugeSize,
                )
                Spacer(Modifier.weight(1f))
                ScoreStrip(
                    state = state,
                    canOpenHistory = canOpenHistory,
                    onOpenHistory = onOpenHistory,
                )
                Spacer(Modifier.height(SlmSpace.md))
                ContextualActionSlot(
                    action = state.action,
                    onPrimaryAction = onPrimaryAction,
                )
                Spacer(Modifier.height(SlmSpace.md))
            }
            AccelDebugPanel(
                visible = debugPanelOpen,
                viewModel = viewModel,
            )
        }
    }
}

@Composable
private fun VoiceIconButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val iconColor = if (enabled) colors.accent else colors.dim
    Box(
        modifier = Modifier
            .size(SlmSpace.touchMin)
            .clip(CircleShape)
            .semantics {
                contentDescription = "速度语音提示"
                stateDescription = if (enabled) "开" else "关"
            }
            .slmPressable(
                pressedScale = 0.92f,
                role = Role.Switch,
                onClickLabel = "切换 60 和 100 语音提示",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(20.dp)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val stroke = Stroke(
                        width = 1.7.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val speaker = Path().apply {
                        moveTo(w * 0.16f, h * 0.39f)
                        lineTo(w * 0.34f, h * 0.39f)
                        lineTo(w * 0.56f, h * 0.21f)
                        lineTo(w * 0.56f, h * 0.79f)
                        lineTo(w * 0.34f, h * 0.61f)
                        lineTo(w * 0.16f, h * 0.61f)
                        close()
                    }
                    onDrawBehind {
                        drawPath(speaker, color = iconColor, style = stroke)
                        if (enabled) {
                            drawArc(
                                color = iconColor,
                                startAngle = -42f,
                                sweepAngle = 84f,
                                useCenter = false,
                                topLeft = Offset(w * 0.48f, h * 0.32f),
                                size = Size(w * 0.26f, h * 0.36f),
                                style = stroke,
                            )
                            drawArc(
                                color = iconColor,
                                startAngle = -46f,
                                sweepAngle = 92f,
                                useCenter = false,
                                topLeft = Offset(w * 0.50f, h * 0.20f),
                                size = Size(w * 0.42f, h * 0.60f),
                                style = stroke,
                            )
                        } else {
                            drawLine(
                                color = iconColor,
                                start = Offset(w * 0.70f, h * 0.38f),
                                end = Offset(w * 0.90f, h * 0.62f),
                                strokeWidth = stroke.width,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = iconColor,
                                start = Offset(w * 0.90f, h * 0.38f),
                                end = Offset(w * 0.70f, h * 0.62f),
                                strokeWidth = stroke.width,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                },
        )
    }
}

@Composable
private fun HistoryIconButton(
    hasRecords: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val iconColor = if (enabled) colors.text else colors.dim
    val dotColor = colors.accent
    Box(
        modifier = Modifier
            .size(SlmSpace.touchMin)
            .clip(CircleShape)
            .semantics { contentDescription = "历史记录" }
            .slmPressable(
                enabled = enabled,
                pressedScale = 0.92f,
                role = Role.Button,
                onClickLabel = "查看历史记录",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(20.dp)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val stroke = Stroke(
                        width = 1.7.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val r = w * 0.38f
                    val center = Offset(w * 0.50f, h * 0.52f)
                    onDrawBehind {
                        drawCircle(
                            color = iconColor,
                            radius = r,
                            center = center,
                            style = stroke,
                        )
                        drawLine(
                            color = iconColor,
                            start = center,
                            end = Offset(center.x, center.y - r * 0.52f),
                            strokeWidth = stroke.width,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = iconColor,
                            start = center,
                            end = Offset(center.x + r * 0.42f, center.y + r * 0.16f),
                            strokeWidth = stroke.width,
                            cap = StrokeCap.Round,
                        )
                        if (hasRecords) {
                            drawCircle(
                                color = dotColor,
                                radius = 2.6.dp.toPx(),
                                center = Offset(w * 0.86f, h * 0.16f),
                            )
                        }
                    }
                },
        )
    }
}

@Composable
private fun AccelGauge(
    state: AccelUiState,
    locationGranted: Boolean,
    diameter: Dp,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val searching = !locationGranted || state.statusKind == AccelStatusKind.WAITING_GPS
    val searchingAlpha = rememberSearchingBreathAlpha(
        active = searching && locationGranted,
        label = "accelSearching",
    )
    // Read in the Canvas draw phase so 20 Hz updates never recompose the gauge tree.
    val progressState = animateFloatAsState(
        targetValue = state.progress.coerceIn(0f, 1f),
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.AccelGaugeSpring),
        label = "accelGaugeProgress",
    )
    val heroColor by animateColorAsState(
        targetValue = when {
            searching -> colors.muted
            state.statusKind == AccelStatusKind.FINISHED_INVALID -> colors.amber
            else -> colors.text
        },
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
        label = "accelHeroColor",
    )
    val density = LocalDensity.current
    val heroSize = with(density) { (diameter * 0.305f).toSp() }
    val unitSize = with(density) { 12.dp.toSp() }

    val trackColor = colors.gaugeTrack
    val accent = colors.accent
    val blue = colors.blue
    val readyColor = colors.green
    val tickColor = colors.dim.copy(alpha = 0.55f)
    val isReady = state.statusKind == AccelStatusKind.READY_LAUNCH

    Box(
        Modifier
            .size(diameter)
            .semantics {
                contentDescription = if (searching) {
                    "零百加速，等待定位"
                } else {
                    "零百加速计时 ${state.timerText} 秒，当前时速 ${state.speedKmh} 公里"
                }
                liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = diameter.toPx() * 0.0405f
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            val trackAlpha = if (searching && locationGranted) searchingAlpha.value else 1f
            drawArc(
                color = trackColor,
                startAngle = GAUGE_START_ANGLE_DEG,
                sweepAngle = GAUGE_SWEEP_ANGLE_DEG,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                alpha = trackAlpha,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            // Subtle 60 km/h milestone notch on the track.
            val radius = (size.width - stroke) / 2f
            val angle60Rad = Math.toRadians((GAUGE_START_ANGLE_DEG + GAUGE_SWEEP_ANGLE_DEG * GAUGE_TICK_60_FRAC).toDouble())
            val cx = size.width / 2f
            val cy = size.height / 2f
            drawCircle(
                color = tickColor,
                radius = stroke * 0.20f,
                center = Offset(
                    x = cx + (radius * cos(angle60Rad)).toFloat(),
                    y = cy + (radius * sin(angle60Rad)).toFloat(),
                ),
                alpha = trackAlpha,
            )

            val p = progressState.value
            if (p > 0.001f) {
                drawArc(
                    brush = Brush.linearGradient(listOf(accent, blue)),
                    startAngle = GAUGE_START_ANGLE_DEG,
                    sweepAngle = GAUGE_SWEEP_ANGLE_DEG * p,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            } else if (isReady) {
                // Crisp subtle start dot when standstill-confirmed and ready to launch.
                val startRad = Math.toRadians(GAUGE_START_ANGLE_DEG.toDouble())
                drawCircle(
                    color = readyColor,
                    radius = stroke * 0.42f,
                    center = Offset(
                        x = cx + (radius * cos(startRad)).toFloat(),
                        y = cy + (radius * sin(startRad)).toFloat(),
                    ),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(
                targetState = searching,
                transitionSpec = {
                    val enterSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
                    val exitSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
                    fadeIn(enterSpec) togetherWith fadeOut(exitSpec)
                },
                label = "accelHeroMode",
            ) { isSearching ->
                Text(
                    text = if (isSearching) "—" else state.timerText,
                    color = heroColor,
                    style = SlmTypeTokens.heroNumber(heroSize, FontWeight.Light),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer {
                        alpha = if (isSearching && locationGranted) searchingAlpha.value else 1f
                    },
                )
            }
            Text(
                text = "SEC",
                color = colors.muted,
                style = SlmTypography.labelSmall.copy(
                    fontSize = unitSize,
                    lineHeight = unitSize,
                    letterSpacing = 3.sp,
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(top = 12.dp, start = 1.5.dp),
            )
            Box(
                modifier = Modifier
                    .padding(top = 18.dp)
                    .height(27.dp),
                contentAlignment = Alignment.Center,
            ) {
                GaugeSubSlot(state = state, locationGranted = locationGranted)
            }
        }
    }
}

@Composable
private fun GaugeSubSlot(
    state: AccelUiState,
    locationGranted: Boolean,
) {
    val colors = LocalSlmColors.current
    when {
        !locationGranted -> MinimalPill(
            text = "无权限",
            bg = colors.amberDim,
            fg = colors.amber,
        )
        state.statusKind == AccelStatusKind.WAITING_GPS -> Unit
        state.statusKind == AccelStatusKind.READY_LAUNCH -> MinimalPill(
            text = "就绪",
            bg = colors.greenDim,
            fg = colors.green,
        )
        state.statusKind == AccelStatusKind.WAITING_STANDSTILL -> {
            if (state.speedKmh > 0) {
                Text(
                    text = "${state.speedKmh} km/h",
                    color = colors.muted,
                    style = SlmTypeTokens.tabular.copy(
                        fontSize = SlmTypography.bodySmall.fontSize,
                        lineHeight = SlmTypography.bodySmall.lineHeight,
                    ),
                    maxLines = 1,
                )
            } else {
                Text(
                    text = "停稳中",
                    color = colors.dim,
                    style = SlmTypography.labelSmall,
                    maxLines = 1,
                )
            }
        }
        state.statusKind == AccelStatusKind.RUNNING -> {
            Text(
                text = "${state.speedKmh} km/h",
                color = colors.muted,
                style = SlmTypeTokens.tabular.copy(
                    fontSize = SlmTypography.bodySmall.fontSize,
                    lineHeight = SlmTypography.bodySmall.lineHeight,
                ),
                maxLines = 1,
            )
        }
        state.statusKind == AccelStatusKind.FINISHED_VALID -> {
            if (state.isNewBest) {
                MinimalPill(
                    text = "新纪录",
                    bg = colors.accentDim,
                    fg = colors.accent,
                )
            }
        }
        state.statusKind == AccelStatusKind.FINISHED_INVALID -> {
            MinimalPill(
                text = state.invalidBadge ?: "无效",
                bg = colors.amberDim,
                fg = colors.amber,
            )
        }
    }
}

@Composable
private fun MinimalPill(
    text: String,
    bg: Color,
    fg: Color,
) {
    Box(
        modifier = Modifier
            .clip(SlmShapes.pill)
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            style = SlmTypography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ScoreStrip(
    state: AccelUiState,
    canOpenHistory: Boolean,
    onOpenHistory: () -> Unit,
) {
    val colors = LocalSlmColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .slmFloatingCard(shape = SlmShapes.lg, elevation = 6.dp)
            .slmPressable(
                enabled = canOpenHistory,
                pressedScale = 0.99f,
                pressedAlpha = 0.88f,
                haptic = false,
                onClickLabel = "查看零百历史记录",
                onClick = onOpenHistory,
            )
            .padding(horizontal = SlmSpace.xs, vertical = SlmSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScoreMetric("0–60", state.zeroTo60Text, Modifier.weight(1f), colors)
        ThinDivider(colors)
        ScoreMetric("0–100", state.zeroTo100Text, Modifier.weight(1f), colors)
        ThinDivider(colors)
        ScoreMetric("最佳", state.bestText, Modifier.weight(1f), colors)
    }
}

@Composable
private fun ContextualActionSlot(
    action: AccelAction,
    onPrimaryAction: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = action,
            transitionSpec = {
                val enter = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
                val exit = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
                fadeIn(enter) togetherWith fadeOut(exit)
            },
            label = "accelActionSlot",
        ) { current ->
            when (current) {
                AccelAction.NONE -> Spacer(Modifier.height(48.dp))
                AccelAction.CANCEL -> ActionPill(
                    label = "取消",
                    bg = colors.redDim,
                    fg = colors.red,
                    border = colors.red.copy(alpha = 0.35f),
                    onClick = onPrimaryAction,
                )
                AccelAction.RETRY -> ActionPill(
                    label = "重测",
                    bg = colors.accentDim,
                    fg = colors.accent,
                    border = colors.accent.copy(alpha = 0.35f),
                    onClick = onPrimaryAction,
                )
            }
        }
    }
}

@Composable
private fun ActionPill(
    label: String,
    bg: Color,
    fg: Color,
    border: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .widthIn(min = 132.dp)
            .height(44.dp)
            .clip(SlmShapes.pill)
            .background(bg)
            .border(0.5.dp, border, SlmShapes.pill)
            .slmPressable(
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            )
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            style = SlmTypography.labelLarge,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ThinDivider(colors: SlmColors) {
    Box(
        Modifier
            .width(0.5.dp)
            .height(24.dp)
            .background(colors.hairline),
    )
}

@Composable
private fun ScoreMetric(
    label: String,
    value: String,
    modifier: Modifier,
    colors: SlmColors,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = colors.text,
            style = SlmTypeTokens.tabular.copy(
                fontSize = SlmTypography.bodyLarge.fontSize,
                lineHeight = SlmTypography.bodyLarge.lineHeight,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            color = colors.dim,
            style = SlmTypography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun rememberSearchingBreathAlpha(active: Boolean, label: String): State<Float> {
    val reducedMotion = rememberReducedMotion()
    if (!active) {
        return remember { mutableFloatStateOf(1f) }
    }
    if (reducedMotion) {
        return remember { mutableFloatStateOf(0.60f) }
    }
    val infinite = rememberInfiniteTransition(label = label)
    return infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = SlmMotion.SineBreathEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "${label}_alpha",
    )
}

@Composable
private fun AccelHistoryView(
    state: AccelUiState,
    onBack: () -> Unit,
    onToggleExpand: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onClearAll: () -> Unit,
) {
    val colors = LocalSlmColors.current
    var showClearConfirm by remember { mutableStateOf(false) }
    var pendingDeleteId by remember { mutableStateOf<Long?>(null) }

    Column(Modifier.fillMaxSize()) {
        SlmTopBar(
            title = "记录",
            onBack = onBack,
            trailing = {
                if (state.history.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = SlmSpace.touchMin)
                            .clip(SlmShapes.pill)
                            .slmPressable(
                                role = Role.Button,
                                onClickLabel = "清空全部历史记录",
                                onClick = { showClearConfirm = true },
                            )
                            .padding(horizontal = SlmSpace.sm),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "清空",
                            color = colors.red,
                            style = SlmTypography.bodyMedium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            },
        )

        if (state.history.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = SlmSpace.screenH),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "暂无记录",
                    color = colors.muted,
                    style = SlmTypography.bodyLarge,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = SlmSpace.screenH,
                    end = SlmSpace.screenH,
                    top = SlmSpace.xs,
                    bottom = SlmSpace.sectionGap,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "summary") {
                    HistorySummaryCard(
                        bestText = state.bestText,
                        bestDateMs = state.bestDateMs,
                        validCount = state.historyValidCount,
                        totalCount = state.history.size,
                    )
                }
                items(state.history, key = { it.id }) { item ->
                    val expanded = state.expandedHistoryId == item.id
                    val detail = state.expandedDetail?.takeIf { it.id == item.id }
                    val loading = state.loadingDetailId == item.id
                    AccelHistoryCard(
                        item = item,
                        expanded = expanded,
                        detail = detail,
                        loading = loading,
                        onToggleExpand = { onToggleExpand(item.id) },
                        onDelete = { pendingDeleteId = item.id },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    pendingDeleteId?.let { targetId ->
        SlmDialog(
            title = "删除这条记录？",
            onDismiss = { pendingDeleteId = null },
            confirmLabel = "删除",
            confirmDestructive = true,
            onConfirm = {
                pendingDeleteId = null
                onDelete(targetId)
            },
        ) {}
    }

    if (showClearConfirm) {
        SlmDialog(
            title = "清空全部记录？",
            onDismiss = { showClearConfirm = false },
            confirmLabel = "清空",
            confirmDestructive = true,
            onConfirm = {
                showClearConfirm = false
                onClearAll()
            },
        ) {
            Text(
                text = "将删除全部 ${state.history.size} 条记录，操作不可恢复。",
                color = colors.muted,
                style = SlmTypography.bodyMedium,
            )
        }
    }
}

@Composable
private fun HistorySummaryCard(
    bestText: String,
    bestDateMs: Long?,
    validCount: Int,
    totalCount: Int,
) {
    val colors = LocalSlmColors.current
    val bestDate = bestDateMs?.let { AccelHistoryFormatter.formatTimestamp(it) }.orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SlmShapes.lg)
            .background(colors.surface)
            .border(0.5.dp, colors.hairline, SlmShapes.lg)
            .padding(horizontal = SlmSpace.md, vertical = SlmSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "最佳",
                color = colors.muted,
                style = SlmTypography.labelSmall,
            )
            Text(
                text = bestText,
                color = if (bestText != "—") colors.accent else colors.text,
                style = SlmTypeTokens.tabular.copy(
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (bestDate.isNotBlank()) {
                Text(
                    text = bestDate,
                    color = colors.dim,
                    style = SlmTypography.labelSmall,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        ThinDivider(colors)
        Column(
            modifier = Modifier
                .weight(0.8f)
                .padding(start = SlmSpace.md),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = "有效 / 总计",
                color = colors.muted,
                style = SlmTypography.labelSmall,
            )
            Text(
                text = "$validCount / $totalCount",
                color = colors.text,
                style = SlmTypeTokens.tabular.copy(
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun AccelHistoryCard(
    item: AccelHistoryItem,
    expanded: Boolean,
    detail: AccelHistoryDetail?,
    loading: Boolean,
    onToggleExpand: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val sizeSpec = SlmMotion.motionOrSnap<IntSize>(reducedMotion, SlmMotion.snappySpring())
    val fadeInSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val fadeOutSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)

    val timeLabel = AccelHistoryFormatter.formatTimestamp(item.startedAtMs)
    val meta = listOfNotNull(
        timeLabel.takeIf { it.isNotBlank() },
        item.qualityText,
    ).joinToString(" · ")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(SlmShapes.lg)
            .background(colors.surface)
            .border(
                width = 0.5.dp,
                color = if (item.isBest) colors.accent.copy(alpha = 0.45f) else colors.hairline,
                shape = SlmShapes.lg,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = SlmSpace.md, end = SlmSpace.xs, top = SlmSpace.sm, bottom = SlmSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(SlmShapes.sm)
                    .slmPressable(
                        pressedScale = 0.99f,
                        pressedAlpha = 0.80f,
                        haptic = false,
                        role = Role.Button,
                        onClickLabel = if (expanded) "收起详情" else "展开详情",
                        onClick = onToggleExpand,
                    )
                    .padding(vertical = 2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (item.valid) item.durationText else "无效",
                        color = if (item.valid) colors.text else colors.amber,
                        style = SlmTypeTokens.tabular.copy(
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                    )
                    if (item.isBest) {
                        Box(
                            modifier = Modifier
                                .clip(SlmShapes.xs)
                                .background(colors.accentDim)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "最佳",
                                color = colors.accent,
                                style = SlmTypography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        color = colors.muted,
                        style = SlmTypeTokens.tabular.copy(
                            fontSize = SlmTypography.bodySmall.fontSize,
                            lineHeight = SlmTypography.bodySmall.lineHeight,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (!item.reason.isNullOrBlank()) {
                    Text(
                        text = item.reason,
                        color = colors.dim,
                        style = SlmTypography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "删除记录" }
                    .slmPressable(
                        pressedScale = 0.92f,
                        pressedAlpha = 0.72f,
                        onClickLabel = "删除该条记录",
                        onClick = onDelete,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Spacer(
                    modifier = Modifier
                        .size(9.dp)
                        .drawWithCache {
                            val sw = 1.6.dp.toPx()
                            onDrawBehind {
                                drawLine(
                                    color = colors.dim,
                                    start = Offset(0f, 0f),
                                    end = Offset(size.width, size.height),
                                    strokeWidth = sw,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = colors.dim,
                                    start = Offset(size.width, 0f),
                                    end = Offset(0f, size.height),
                                    strokeWidth = sw,
                                    cap = StrokeCap.Round,
                                )
                            }
                        },
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(sizeSpec, expandFrom = Alignment.Top) + fadeIn(fadeInSpec),
            exit = shrinkVertically(sizeSpec, shrinkTowards = Alignment.Top) + fadeOut(fadeOutSpec),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = SlmSpace.md, end = SlmSpace.md, bottom = SlmSpace.md),
            ) {
                HorizontalDivider(thickness = 0.5.dp, color = colors.hairline)
                Spacer(Modifier.height(10.dp))
                if (loading && detail == null) {
                    Text(
                        text = "读取中…",
                        color = colors.muted,
                        style = SlmTypography.bodySmall,
                    )
                } else if (detail != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SlmShapes.md)
                            .background(colors.surface2)
                            .padding(horizontal = SlmSpace.xs, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DetailMetric("0–60", detail.zeroTo60Text, Modifier.weight(1f), colors)
                        ThinDivider(colors)
                        DetailMetric("平均加速", detail.totalGText, Modifier.weight(1f), colors)
                        ThinDivider(colors)
                        DetailMetric("起步辅助", detail.assistText, Modifier.weight(1f), colors)
                    }
                    if (detail.segments.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        val rows = detail.segments.chunked(2)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            rows.forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    pair.forEach { seg ->
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(SlmShapes.sm)
                                                .background(colors.surface2)
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = seg.rangeLabel,
                                                color = colors.muted,
                                                style = SlmTypeTokens.tabular.copy(
                                                    fontSize = 11.sp,
                                                    lineHeight = 14.sp,
                                                ),
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = seg.durationText,
                                                color = if (seg.valid) colors.text else colors.dim,
                                                style = SlmTypeTokens.tabular.copy(
                                                    fontSize = 12.sp,
                                                    lineHeight = 16.sp,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    if (pair.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetric(
    label: String,
    value: String,
    modifier: Modifier,
    colors: SlmColors,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = colors.text,
            style = SlmTypeTokens.tabular.copy(
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            color = colors.dim,
            style = SlmTypography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
