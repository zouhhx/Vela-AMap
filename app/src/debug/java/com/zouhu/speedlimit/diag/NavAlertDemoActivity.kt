package com.zouhu.speedlimit.diag

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.domain.engine.NavAlertResolver
import com.zouhu.speedlimit.ui.nav.NavHud
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.SpeedLimitMeterTheme
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Debug-only full-screen sandbox for visually verifying AMap navigation speed-camera,
 * interval-speed, structured-lane, and overspeed HUD states without driving on a live road.
 *
 * Feeds scripted frames directly through the production [NavAlertResolver] and [NavHud],
 * observing live Settings (`thresholdPct`, `appearanceMode`, `keepScreenOn`) while never touching
 * [com.zouhu.speedlimit.data.nav.AmapNavSource] or [com.zouhu.speedlimit.service.CruiseService].
 */
class NavAlertDemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val settingsRepo = AppGraph.settingsRepository(this)
        lifecycleScope.launch {
            settingsRepo.settings.collect { s ->
                if (s.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        setContent {
            val settings by settingsRepo.settings.collectAsStateWithLifecycle(initialValue = settingsRepo.latest)
            val hourOfDay = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
            val resolvedTheme = ThemePolicy.resolve(
                mode = settings.appearanceMode,
                systemDark = isSystemInDarkTheme(),
                navActive = true,
                hourOfDay = hourOfDay,
            )
            val navDark = resolvedTheme.navDark
            LaunchedEffect(navDark) {
                window.setBackgroundDrawable(ColorDrawable(if (navDark) 0xFF0A0F14.toInt() else 0xFFE8EEF5.toInt()))
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !navDark
                    isAppearanceLightNavigationBars = !navDark
                }
            }

            SpeedLimitMeterTheme(darkTheme = navDark) {
                NavAlertDemoScreen(
                    thresholdPct = settings.thresholdPct,
                    navDark = navDark,
                    onExit = { finish() },
                )
            }
        }
    }
}

@Composable
private fun NavAlertDemoScreen(
    thresholdPct: Int,
    navDark: Boolean,
    onExit: () -> Unit,
) {
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(true) }
    var fullView by remember { mutableStateOf(false) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var navDetached by remember { mutableStateOf(false) }
    var showOverlayCard by remember { mutableStateOf(true) }
    var dragCount by remember { mutableIntStateOf(0) }

    // Smooth road chevron scroll for visual motion cues.
    var roadPhase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var lastTick = SystemClock.elapsedRealtime()
        while (playing) {
            delay(80L)
            val now = SystemClock.elapsedRealtime()
            val dt = (now - lastTick).coerceIn(0L, 250L)
            lastTick = now
            roadPhase = (roadPhase + dt / 1_200f) % 1f
            val next = (elapsedMs + dt).coerceAtMost(NavAlertDemoScenario.totalDurationMs)
            elapsedMs = next
            if (next >= NavAlertDemoScenario.totalDurationMs) {
                playing = false
            }
        }
    }

    val frame = remember(elapsedMs, thresholdPct, fullView) {
        NavAlertDemoScenario.frameAt(
            elapsedMs = elapsedMs,
            thresholdPct = thresholdPct,
            fullView = fullView,
            nowEpochMs = System.currentTimeMillis(),
        )
    }

    val alert = remember(frame.nav, frame.cruise, thresholdPct) {
        NavAlertResolver.resolve(
            nav = frame.nav,
            cruise = frame.cruise,
            thresholdPct = thresholdPct,
        )
    }

    fun jumpToStep(targetIndex: Int) {
        val clamped = targetIndex.coerceIn(0, NavAlertDemoScenario.steps.lastIndex)
        elapsedMs = NavAlertDemoScenario.stepStartMs(clamped)
        playing = true
    }

    fun restart() {
        elapsedMs = 0L
        playing = true
    }

    Box(Modifier.fillMaxSize()) {
        // Interactive mock road surface: dragging verifies full-screen red edge glow is 100%
        // touch-transparent and exercises the real NavRecenterPill ("回正").
        DemoRoadBackdrop(
            dark = navDark,
            fullView = fullView,
            panOffset = panOffset,
            roadPhase = roadPhase,
            onDrag = { delta ->
                if (!fullView) {
                    panOffset = Offset(
                        x = (panOffset.x + delta.x).coerceIn(-220f, 220f),
                        y = (panOffset.y + delta.y).coerceIn(-260f, 260f),
                    )
                    navDetached = true
                    dragCount += 1
                }
            },
            onTapRoad = { showOverlayCard = !showOverlayCard },
        )

        // Production NavHud + production NavAlertResolver output.
        NavHud(
            nav = frame.nav,
            alert = alert,
            onExit = onExit,
            onToggleFullView = {
                fullView = !fullView
                if (!fullView) {
                    panOffset = Offset.Zero
                    navDetached = false
                }
            },
            navDetached = navDetached,
            onNavRecenter = {
                panOffset = Offset.Zero
                navDetached = false
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Compact floating demo controller parked in the open center road band so it never
        // covers the top unified card, bottom-left speed/average cards, recenter pill, or ETA strip.
        val reducedMotion = rememberReducedMotion()
        AnimatedVisibility(
            visible = showOverlayCard,
            enter = fadeIn(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)),
            exit = fadeOut(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)),
            modifier = Modifier
                .align(BiasAlignment(0f, -0.07f))
                .padding(horizontal = 16.dp),
        ) {
            DemoControlCard(
                frame = frame,
                thresholdPct = thresholdPct,
                playing = playing,
                dragCount = dragCount,
                onPrev = { jumpToStep(frame.stepIndex - 1) },
                onTogglePlay = {
                    if (frame.finished) {
                        restart()
                    } else {
                        playing = !playing
                    }
                },
                onNext = { jumpToStep(frame.stepIndex + 1) },
                onRestart = { restart() },
            )
        }
    }
}

@Composable
private fun DemoControlCard(
    frame: NavAlertDemoFrame,
    thresholdPct: Int,
    playing: Boolean,
    dragCount: Int,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onRestart: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val step = frame.step
    Column(
        modifier = Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .clip(SlmShapes.pill)
                        .background(colors.accentDim)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "演示 ${step.stageNumber}/${NavAlertDemoScenario.totalStages}",
                        color = colors.accent,
                        style = SlmTypeTokens.tabular.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Text(
                    text = step.title,
                    color = colors.text,
                    style = SlmTypography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "+$thresholdPct%",
                color = colors.muted,
                style = SlmTypeTokens.tabular.copy(fontSize = 11.sp),
                maxLines = 1,
                softWrap = false,
            )
        }

        Text(
            text = step.expectation,
            color = colors.muted,
            style = SlmTypography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        // Step progress track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(SlmShapes.pill)
                .background(colors.surface2),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frame.totalProgress.coerceIn(0.02f, 1f))
                    .height(3.dp)
                    .background(colors.accent),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DemoPillButton(
                label = "上一段",
                enabled = frame.stepIndex > 0,
                onClick = onPrev,
                modifier = Modifier.weight(1f),
            )
            DemoPillButton(
                label = when {
                    frame.finished -> "重播"
                    playing -> "暂停"
                    else -> "继续"
                },
                accent = true,
                onClick = onTogglePlay,
                modifier = Modifier.weight(1.1f),
            )
            DemoPillButton(
                label = "下一段",
                enabled = frame.stepIndex < NavAlertDemoScenario.steps.lastIndex,
                onClick = onNext,
                modifier = Modifier.weight(1f),
            )
            DemoPillButton(
                label = "重播",
                onClick = onRestart,
                modifier = Modifier.weight(0.85f),
            )
        }

        val hint = if (dragCount > 0) {
            "背景已拖动（触摸穿透正常）· 点空白道路可隐藏本浮层"
        } else {
            "拖动空白道路可验红光穿透与「回正」· 轻点道路隐藏浮层"
        }
        Text(
            text = hint,
            color = colors.muted.copy(alpha = 0.8f),
            style = SlmTypography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DemoPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
) {
    val colors = LocalSlmColors.current
    val bg = when {
        !enabled -> colors.surface2.copy(alpha = 0.45f)
        accent -> colors.accentDim
        else -> colors.surface2
    }
    val fg = when {
        !enabled -> colors.muted.copy(alpha = 0.45f)
        accent -> colors.accent
        else -> colors.text
    }
    val borderColor = if (accent && enabled) colors.accent.copy(alpha = 0.4f) else Color.Transparent
    Box(
        modifier = modifier
            .heightIn(min = 34.dp)
            .clip(SlmShapes.sm)
            .background(bg)
            .border(0.5.dp, borderColor, SlmShapes.sm)
            .then(
                if (enabled) {
                    Modifier.slmPressable(onClickLabel = label, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = SlmSpace.xs),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            style = SlmTypography.labelMedium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun DemoRoadBackdrop(
    dark: Boolean,
    fullView: Boolean,
    panOffset: Offset,
    roadPhase: Float,
    onDrag: (Offset) -> Unit,
    onTapRoad: () -> Unit,
) {
    val bgColor = if (dark) Color(0xFF10161D) else Color(0xFFE7EEF6)
    val landBlock = if (dark) Color(0xFF16202A) else Color(0xFFD9E6DC)
    val roadSurface = if (dark) Color(0xFF222D38) else Color(0xFF34414E)
    val laneMark = if (dark) Color(0x44FFFFFF) else Color(0x66FFFFFF)
    val routeGreen = if (dark) Color(0xFF16A34A) else Color(0xFF16A34A)
    val puckBlue = Color(0xFF0A84FF)

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTapRoad() })
            },
    ) {
        drawRect(bgColor)
        val cx = size.width * 0.5f + panOffset.x
        val cy = size.height * 0.72f + panOffset.y

        // Subtle side blocks for map depth
        drawRect(
            color = landBlock,
            topLeft = Offset(panOffset.x - 40f, panOffset.y + size.height * 0.2f),
            size = Size(size.width * 0.26f, size.height * 0.5f),
        )
        drawRect(
            color = landBlock,
            topLeft = Offset(size.width * 0.78f + panOffset.x, panOffset.y + size.height * 0.3f),
            size = Size(size.width * 0.28f, size.height * 0.45f),
        )

        val roadWidth = if (fullView) size.width * 0.10f else size.width * 0.34f
        drawRect(
            color = roadSurface,
            topLeft = Offset(cx - roadWidth / 2f, 0f),
            size = Size(roadWidth, size.height),
        )

        // Dashed lane markings moving downward
        val dashLen = 42.dp.toPx()
        val gapLen = 38.dp.toPx()
        val stepLen = dashLen + gapLen
        val phasePx = roadPhase * stepLen
        val laneX1 = cx - roadWidth * 0.17f
        val laneX2 = cx + roadWidth * 0.17f
        var y = -stepLen + phasePx
        while (y < size.height + stepLen) {
            drawLine(
                color = laneMark,
                start = Offset(laneX1, y),
                end = Offset(laneX1, y + dashLen),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = laneMark,
                start = Offset(laneX2, y),
                end = Offset(laneX2, y + dashLen),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            y += stepLen
        }

        // Green guided route ribbon
        val routeWidth = if (fullView) 8.dp.toPx() else 14.dp.toPx()
        drawLine(
            color = routeGreen,
            start = Offset(cx, size.height),
            end = Offset(cx, 0f),
            strokeWidth = routeWidth,
        )

        // Navigation car arrow puck
        val puckR = 22.dp.toPx()
        drawCircle(
            color = Color.White,
            radius = puckR,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = puckBlue.copy(alpha = 0.25f),
            radius = puckR + 5.dp.toPx(),
            center = Offset(cx, cy),
            style = Stroke(width = 2.dp.toPx()),
        )
        val arrow = Path().apply {
            moveTo(cx, cy - puckR * 0.56f)
            lineTo(cx + puckR * 0.44f, cy + puckR * 0.44f)
            lineTo(cx, cy + puckR * 0.20f)
            lineTo(cx - puckR * 0.44f, cy + puckR * 0.44f)
            close()
        }
        drawPath(arrow, color = puckBlue)
    }
}
