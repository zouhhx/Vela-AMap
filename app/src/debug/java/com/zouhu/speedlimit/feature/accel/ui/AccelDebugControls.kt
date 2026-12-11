package com.zouhu.speedlimit.feature.accel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.data.tts.VoiceConfig
import com.zouhu.speedlimit.feature.accel.AccelDebugScenario
import com.zouhu.speedlimit.feature.accel.AccelDebugTimelines
import com.zouhu.speedlimit.feature.accel.AccelViewModel
import com.zouhu.speedlimit.feature.accel.AccelVoiceCue
import com.zouhu.speedlimit.ui.component.SlmSwitch
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Debug-only top-bar toggle for the desk simulation & voice audition drawer.
 * Replaced by a zero-op stub in `app/src/release`.
 */
@Composable
internal fun AccelDebugTrigger(
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalSlmColors.current
    Box(
        modifier = Modifier
            .padding(end = 4.dp)
            .height(28.dp)
            .clip(SlmShapes.pill)
            .background(if (active) colors.accentDim else colors.surface2)
            .border(
                width = 0.5.dp,
                color = if (active) colors.accent.copy(alpha = 0.5f) else colors.hairline,
                shape = SlmShapes.pill,
            )
            .semantics { contentDescription = "零百模拟调试" }
            .slmPressable(
                pressedScale = 0.94f,
                role = Role.Button,
                onClickLabel = "展开或收起零百模拟调试面板",
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "模拟",
            color = if (active) colors.accent else colors.muted,
            style = SlmTypography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Debug-only desk verification panel: runs realistic 1 Hz synthetic scenarios through the
 * real AccelViewModel + ZeroHundredSession + AccelSpeedFilter + SoundPool pipeline, and lets
 * the user audition all 5 pre-baked MiMo voices ("60" / "100") offline.
 */
@Composable
internal fun AccelDebugPanel(
    visible: Boolean,
    viewModel: AccelViewModel,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var runningScenario by remember { mutableStateOf<AccelDebugScenario?>(null) }
    var persistToHistory by remember { mutableStateOf(false) }
    var selectedVoice by remember { mutableStateOf(viewModel.currentConfiguredMimoVoice()) }

    DisposableEffect(visible) {
        if (!visible) {
            activeJob?.cancel()
            activeJob = null
            runningScenario = null
            viewModel.setDebugSimulationMode(active = false)
            viewModel.debugRestoreConfiguredVoice()
        }
        onDispose {
            activeJob?.cancel()
            activeJob = null
            runningScenario = null
            viewModel.setDebugSimulationMode(active = false)
            viewModel.debugRestoreConfiguredVoice()
        }
    }

    fun runScenario(scenario: AccelDebugScenario) {
        activeJob?.cancel()
        runningScenario = scenario
        if (scenario == AccelDebugScenario.WAITING_GPS) {
            viewModel.setDebugSimulationMode(active = true, persistRuns = false)
            viewModel.debugClearFix()
            runningScenario = null
            return
        }
        viewModel.setDebugSimulationMode(active = true, persistRuns = persistToHistory)
        activeJob = scope.launch {
            for (step in AccelDebugTimelines.stepsFor(scenario)) {
                if (step.delayMs > 0L) delay(step.delayMs)
                when {
                    step.clearFix -> viewModel.debugClearFix()
                    step.accelMps2 != null -> viewModel.injectDebugAccel(step.accelMps2)
                    step.speedKmh != null -> viewModel.injectDebugFix(step.speedKmh)
                }
            }
            runningScenario = null
        }
    }

    val sizeSpec = SlmMotion.motionOrSnap<IntSize>(reducedMotion, SlmMotion.snappySpring())
    val fadeInSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val fadeOutSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(sizeSpec, expandFrom = Alignment.Bottom) + fadeIn(fadeInSpec),
        exit = shrinkVertically(sizeSpec, shrinkTowards = Alignment.Bottom) + fadeOut(fadeOutSpec),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = SlmSpace.screenH, end = SlmSpace.screenH, bottom = SlmSpace.sm)
                .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true, elevation = 8.dp)
                .padding(SlmSpace.md),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (runningScenario != null) colors.green else colors.accent),
                    )
                    Text(
                        text = runningScenario?.let { "运行中 · ${it.label}" } ?: "桌面模拟（仅 Debug）",
                        color = colors.text,
                        style = SlmTypography.labelLarge,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "写入历史",
                        color = colors.muted,
                        style = SlmTypography.labelSmall,
                    )
                    SlmSwitch(
                        checked = persistToHistory,
                        onCheckedChange = { persistToHistory = it },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AccelDebugScenario.entries.forEach { scenario ->
                    val active = runningScenario == scenario
                    DebugChip(
                        text = scenario.label,
                        selected = active,
                        onClick = { runScenario(scenario) },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VoiceConfig.MIMO_VOICE_OPTIONS.forEach { option ->
                    DebugChip(
                        text = option.label,
                        selected = selectedVoice == option.id,
                        onClick = { selectedVoice = option.id },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DebugActionChip(
                    text = "试听「六十」",
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.debugAuditionVoice(selectedVoice, AccelVoiceCue.SPEED_60) },
                )
                DebugActionChip(
                    text = "试听「一百」",
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.debugAuditionVoice(selectedVoice, AccelVoiceCue.SPEED_100) },
                )
            }
        }
    }
}

@Composable
private fun DebugChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalSlmColors.current
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(SlmShapes.pill)
            .background(if (selected) colors.accentDim else colors.surface2)
            .border(
                width = 0.5.dp,
                color = if (selected) colors.accent.copy(alpha = 0.45f) else colors.hairline,
                shape = SlmShapes.pill,
            )
            .slmPressable(
                pressedScale = 0.94f,
                role = Role.Button,
                onClickLabel = text,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) colors.accent else colors.text,
            style = SlmTypography.labelSmall,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun DebugActionChip(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalSlmColors.current
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(SlmShapes.sm)
            .background(colors.accentDim)
            .border(0.5.dp, colors.accent.copy(alpha = 0.35f), SlmShapes.sm)
            .slmPressable(
                pressedScale = 0.96f,
                role = Role.Button,
                onClickLabel = text,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.accent,
            style = SlmTypography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
        )
    }
}
