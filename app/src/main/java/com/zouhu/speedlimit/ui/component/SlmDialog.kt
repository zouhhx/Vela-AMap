package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import com.zouhu.speedlimit.ui.theme.slmPressable

/**
 * Lightweight Apple-style alert replacing the Material 3 `AlertDialog`.
 *
 * Uses a 24dp concentric card on the shared floating material, a plain 40% scrim, and a
 * spring scale-in so the sheet settles physically instead of popping. Dismissing by
 * tapping the scrim is supported; the confirm action can be disabled without losing the
 * press feedback.
 */
@Composable
fun SlmDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String = "取消",
    confirmEnabled: Boolean = true,
    confirmDestructive: Boolean = false,
    text: @Composable () -> Unit,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.40f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(
                visible = shown,
                enter = fadeIn(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)) +
                    scaleIn(
                        SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring),
                        initialScale = 0.94f,
                    ),
                exit = fadeOut(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)) +
                    scaleOut(
                        SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring),
                        targetScale = 0.94f,
                    ),
            ) {
                Column(
                    modifier = modifier
                        .widthIn(max = 320.dp)
                        .padding(horizontal = SlmSpace.screenH)
                        .slmFloatingCard(shape = SlmShapes.card, strongBorder = true)
                        // Swallow taps so pressing the sheet does not dismiss it.
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(SlmSpace.md),
                    verticalArrangement = Arrangement.spacedBy(SlmSpace.sm),
                ) {
                    Text(
                        text = title,
                        color = colors.text,
                        style = SlmTypography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    text()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(SlmSpace.xs),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .slmPressable(
                                    pressedScale = 0.97f,
                                    onClickLabel = dismissLabel,
                                    onClick = onDismiss,
                                )
                                .padding(vertical = SlmSpace.sm),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = dismissLabel,
                                color = colors.muted,
                                style = SlmTypography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .slmPressable(
                                    enabled = confirmEnabled,
                                    pressedScale = 0.97f,
                                    onClickLabel = confirmLabel,
                                    onClick = onConfirm,
                                )
                                .padding(vertical = SlmSpace.sm),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = confirmLabel,
                                color = when {
                                    !confirmEnabled -> colors.dim
                                    confirmDestructive -> colors.red
                                    else -> colors.accent
                                },
                                style = SlmTypography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}
