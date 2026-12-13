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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.ui.component.SevereEdgeGlow
import com.zouhu.speedlimit.ui.component.rememberSeverePulseAlpha
import com.zouhu.speedlimit.ui.screen.CruiseContent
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

/**
 * Debug-only full-screen sandbox for verifying home-screen AMap AimlessMode cruise visuals
 * (speed gauge, speed-camera capsule, and overspeed visual hierarchy) on real devices.
 *
 * Renders the exact production [CruiseContent] over a corner mini-map silhouette, reacts live
 * to Settings (`thresholdPct`, `appearanceMode`, `keepScreenOn`), and never touches live
 * cruise/navigation services.
 */
class CruiseDemoActivity : ComponentActivity() {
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
            val appDark = ThemePolicy.isAppDark(settings.appearanceMode, isSystemInDarkTheme())
            LaunchedEffect(appDark) {
                window.setBackgroundDrawable(ColorDrawable(if (appDark) 0xFF000000.toInt() else 0xFFF2F2F7.toInt()))
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !appDark
                    isAppearanceLightNavigationBars = !appDark
                }
            }

            SpeedLimitMeterTheme(darkTheme = appDark) {
                CruiseDemoScreen(
                    thresholdPct = settings.thresholdPct,
                    appDark = appDark,
                    onExit = { finish() },
                )
            }
        }
    }
}

@Composable
private fun CruiseDemoScreen(
    thresholdPct: Int,
    appDark: Boolean,
    onExit: () -> Unit,
) {
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(true) }
    var showControlCard by remember { mutableStateOf(true) }

    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var lastTick = SystemClock.elapsedRealtime()
        while (playing) {
            delay(80L)
            val now = SystemClock.elapsedRealtime()
            val dt = (now - lastTick).coerceIn(0L, 250L)
            lastTick = now
            val next = (elapsedMs + dt).coerceAtMost(CruiseDemoScenario.totalDurationMs)
            elapsedMs = next
            if (next >= CruiseDemoScenario.totalDurationMs) {
                playing = false
            }
        }
    }

    val frame = remember(elapsedMs, thresholdPct) {
        CruiseDemoScenario.frameAt(
            elapsedMs = elapsedMs,
            thresholdPct = thresholdPct,
        )
    }

    fun jumpToStep(targetIndex: Int) {
        val clamped = targetIndex.coerceIn(0, CruiseDemoScenario.steps.lastIndex)
        elapsedMs = CruiseDemoScenario.stepStartMs(clamped)
        playing = true
    }

    fun restart() {
        elapsedMs = 0L
        playing = true
    }

    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { showControlCard = !showControlCard })
            },
    ) {
        val landscape = maxWidth > maxHeight

        // Realistic corner mini-map silhouette matching CruiseScreen's exact corner geometry
        // (top-right 38% in portrait, right half in landscape) with soft alpha feathering.
        CornerMiniMapBackdrop(
            dark = appDark,
            landscape = landscape,
            modifier = Modifier.fillMaxSize(),
        )

        // Exact production home cruise layout.
        if (landscape) {
            Row(Modifier.fillMaxSize()) {
                CruiseContent(
                    state = frame.uiState,
                    landscape = true,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                Spacer(Modifier.weight(1f))
            }
        } else {
            CruiseContent(
                state = frame.uiState,
                landscape = false,
                modifier = Modifier.fillMaxSize(),
            )
        }

        val severePulseState = rememberSeverePulseAlpha(
            active = frame.severeAlertActive,
            label = "cruiseDemoSevereEdge",
        )
        SevereEdgeGlow(
            active = frame.severeAlertActive,
            pulseAlpha = severePulseState,
        )

        // Collapsible top demo controller: hide with 1 tap anywhere on the screen to inspect
        // 100% unobstructed CruiseContent layout.
        AnimatedVisibility(
            visible = showControlCard,
            enter = fadeIn(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)),
            exit = fadeOut(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)),
            modifier = Modifier
                .align(if (landscape) Alignment.TopEnd else Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            CruiseDemoControlCard(
                frame = frame,
                thresholdPct = thresholdPct,
                playing = playing,
                onPrev = { jumpToStep(frame.stepIndex - 1) },
                onTogglePlay = {
                    if (frame.finished) restart() else playing = !playing
                },
                onNext = { jumpToStep(frame.stepIndex + 1) },
                onRestart = { restart() },
                onExit = onExit,
            )
        }

        AnimatedVisibility(
            visible = !showControlCard,
            enter = fadeIn(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)),
            exit = fadeOut(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .slmFloatingCard(shape = SlmShapes.pill, strongBorder = true)
                    .slmPressable(onClickLabel = "展开演示控制栏", onClick = { showControlCard = true })
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "巡航演示 ${frame.step.stageNumber}/${CruiseDemoScenario.totalStages} · 点此展开",
                    color = colors.muted,
                    style = SlmTypography.labelSmall,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun CruiseDemoControlCard(
    frame: CruiseDemoFrame,
    thresholdPct: Int,
    playing: Boolean,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val step = frame.step
    Column(
        modifier = Modifier
            .widthIn(max = 376.dp)
            .fillMaxWidth()
            .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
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
                        text = "巡航 ${step.stageNumber}/${CruiseDemoScenario.totalStages}",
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
            CruiseDemoButton(
                label = "上一段",
                enabled = frame.stepIndex > 0,
                onClick = onPrev,
                modifier = Modifier.weight(1f),
            )
            CruiseDemoButton(
                label = when {
                    frame.finished -> "重播"
                    playing -> "暂停"
                    else -> "继续"
                },
                accent = true,
                onClick = onTogglePlay,
                modifier = Modifier.weight(1.05f),
            )
            CruiseDemoButton(
                label = "下一段",
                enabled = frame.stepIndex < CruiseDemoScenario.steps.lastIndex,
                onClick = onNext,
                modifier = Modifier.weight(1f),
            )
            CruiseDemoButton(
                label = "重播",
                onClick = onRestart,
                modifier = Modifier.weight(0.8f),
            )
            CruiseDemoButton(
                label = "退出",
                destructive = true,
                onClick = onExit,
                modifier = Modifier.weight(0.8f),
            )
        }

        Text(
            text = "轻点空白处可收起本浮层，完整观察无遮挡巡航排版",
            color = colors.muted.copy(alpha = 0.78f),
            style = SlmTypography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CruiseDemoButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    destructive: Boolean = false,
) {
    val colors = LocalSlmColors.current
    val bg = when {
        !enabled -> colors.surface2.copy(alpha = 0.45f)
        destructive -> colors.redDim
        accent -> colors.accentDim
        else -> colors.surface2
    }
    val fg = when {
        !enabled -> colors.muted.copy(alpha = 0.45f)
        destructive -> colors.red
        accent -> colors.accent
        else -> colors.text
    }
    val borderColor = when {
        !enabled -> Color.Transparent
        destructive -> colors.red.copy(alpha = 0.32f)
        accent -> colors.accent.copy(alpha = 0.4f)
        else -> Color.Transparent
    }
    Box(
        modifier = modifier
            .heightIn(min = 32.dp)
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
private fun CornerMiniMapBackdrop(
    dark: Boolean,
    landscape: Boolean,
    modifier: Modifier = Modifier,
) {
    val mapBg = if (dark) Color(0xFF141C24) else Color(0xFFE7EFF7)
    val park = if (dark) Color(0xFF1A2D24) else Color(0xFFCDE7D1)
    val block = if (dark) Color(0xFF1B2632) else Color(0xFFDBE4EE)
    val road = if (dark) Color(0xFF283543) else Color(0xFFFFFFFF)
    val highway = if (dark) Color(0xFF314D6A) else Color(0xFFD0E3F8)
    val puck = Color(0xFF0A84FF)

    // Apply offscreen DstOut feathering directly to the mini-map region itself (matching
    // MapTransitionLayer's exact 0.38x geometry and 0..42% horizontal / 78..100% vertical stops).
    Box(modifier = modifier) {
        val regionMod = if (landscape) {
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.5f)
        } else {
            Modifier.align(Alignment.TopEnd).fillMaxWidth(0.38f).fillMaxHeight(0.38f)
        }
        Canvas(
            modifier = regionMod
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val hFade = Brush.horizontalGradient(
                        0f to Color.Black,
                        0.13f to Color.Black.copy(alpha = 0.5f),
                        0.42f to Color.Transparent,
                        1f to Color.Transparent,
                    )
                    val vFade = Brush.verticalGradient(
                        0.78f to Color.Transparent,
                        0.90f to Color.Black.copy(alpha = 0.5f),
                        1f to Color.Black,
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(brush = hFade, blendMode = BlendMode.DstOut)
                        if (!landscape) {
                            drawRect(brush = vFade, blendMode = BlendMode.DstOut)
                        }
                    }
                },
        ) {
            drawRect(mapBg)
            drawRect(
                color = park,
                topLeft = Offset(size.width * 0.62f, size.height * 0.22f),
                size = Size(size.width * 0.38f, size.height * 0.28f),
            )
            drawRect(
                color = block,
                topLeft = Offset(size.width * 0.26f, size.height * 0.42f),
                size = Size(size.width * 0.26f, size.height * 0.24f),
            )
            drawLine(
                color = highway,
                start = Offset(size.width * 0.08f, size.height * 0.48f),
                end = Offset(size.width * 0.96f, size.height * 0.06f),
                strokeWidth = 11.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = road,
                start = Offset(size.width * 0.18f, size.height * 0.62f),
                end = Offset(size.width * 0.92f, size.height * 0.88f),
                strokeWidth = 6.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = road,
                start = Offset(size.width * 0.56f, size.height * 0.04f),
                end = Offset(size.width * 0.34f, size.height * 0.94f),
                strokeWidth = 5.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
            val center = Offset(size.width * 0.56f, size.height * 0.52f)
            drawCircle(color = puck.copy(alpha = 0.22f), radius = 14.dp.toPx(), center = center)
            drawCircle(color = Color.White, radius = 6.5.dp.toPx(), center = center)
            drawCircle(color = puck, radius = 4.5.dp.toPx(), center = center)
        }
    }
}
