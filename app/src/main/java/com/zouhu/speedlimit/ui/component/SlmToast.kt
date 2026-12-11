package com.zouhu.speedlimit.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import kotlinx.coroutines.delay

private const val ToastVisibleMs = 1_600L

/** Holds the currently visible transient message, if any. */
@Stable
class SlmToastState {
    var message by mutableStateOf<String?>(null)
        private set

    /** Latest non-null text, kept so the exit animation still has content to render. */
    internal var lastMessage by mutableStateOf("")
        private set

    fun show(text: String) {
        if (text.isBlank()) return
        lastMessage = text
        message = text
    }

    internal fun clear() {
        message = null
    }
}

@Composable
fun rememberSlmToastState(): SlmToastState = remember { SlmToastState() }

/**
 * Transient pill replacing the platform `Toast`, so feedback matches the app's material
 * and motion instead of the OEM's. Announced politely to screen readers.
 */
@Composable
fun SlmToastHost(
    state: SlmToastState,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val slideSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring<IntOffset>())
    val message = state.message

    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        delay(ToastVisibleMs)
        state.clear()
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = fadeIn(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)) +
                slideInVertically(slideSpec) { -it },
            exit = fadeOut(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)) +
                slideOutVertically(slideSpec) { -it },
        ) {
            Text(
                text = state.lastMessage,
                color = colors.text,
                style = SlmTypography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = SlmSpace.screenH, vertical = 8.dp)
                    .slmFloatingCard(shape = SlmShapes.pill, strongBorder = true)
                    .padding(horizontal = SlmSpace.md, vertical = SlmSpace.sm)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
