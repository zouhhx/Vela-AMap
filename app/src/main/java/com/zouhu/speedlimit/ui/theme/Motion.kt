package com.zouhu.speedlimit.ui.theme

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role

/**
 * Single source of truth for Velora's physics-driven motion system.
 *
 * Prefer springs for spatial/scale transitions so interruptions preserve velocity.
 * Reserve tweens strictly for opacity and color crossfades.
 */
object SlmMotion {
    /** 1 Hz GPS cruise speed gauge sweep: smooth, zero overshoot. */
    val GaugeSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 110f,
    )

    /** 20 Hz 0–100 acceleration gauge sweep: brisk tracking without jitter. */
    val AccelGaugeSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 220f,
    )

    /** Route preview & general full-layer spatial transitions. */
    val InteractiveSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 420f,
    )

    /**
     * Home <-> full-screen map expansion/collapse: critically damped (zero overshoot)
     * low-stiffness spring with a velvety ~580 ms deceleration tail, while remaining
     * physically interruptible mid-flight.
     */
    val MapTransitionSpring: SpringSpec<Float> = spring(
        dampingRatio = 1.0f,
        stiffness = 170f,
    )

    /** Soft crossfade durations paired with [MapTransitionSpring]. */
    val MapFadeInSpec: TweenSpec<Float> = tween(
        durationMillis = 320,
        easing = FastOutSlowInEasing,
    )

    val MapFadeOutSpec: TweenSpec<Float> = tween(
        durationMillis = 240,
        easing = FastOutSlowInEasing,
    )

    /** Capsules, limit sign, segmented slider & responsive layout adjustments. */
    val SnappySpring: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 620f,
    )

    /** Physical press-down & release micro-feedback. */
    val PressSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.70f,
        stiffness = 900f,
    )

    val FadeInSpec: TweenSpec<Float> = tween(
        durationMillis = 200,
        easing = FastOutSlowInEasing,
    )

    val FadeOutSpec: TweenSpec<Float> = tween(
        durationMillis = 140,
        easing = FastOutSlowInEasing,
    )

    val ThemeColorSpec: TweenSpec<Color> = tween(
        durationMillis = 240,
        easing = FastOutSlowInEasing,
    )

    /** Smooth sine-like curve for subtle warning breathing (replaces harsh LinearEasing). */
    val SineBreathEasing: Easing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)

    fun <T> interactiveSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 0.88f,
        stiffness = 420f,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> snappySpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 0.82f,
        stiffness = 620f,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> motionOrSnap(
        reducedMotion: Boolean,
        spec: FiniteAnimationSpec<T>,
    ): FiniteAnimationSpec<T> = if (reducedMotion) snap() else spec
}

private fun readReducedMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
}.getOrDefault(false)

/**
 * Process-wide cache for the system "Remove animations" setting.
 *
 * `rememberReducedMotion()` used to do one synchronous `Settings.Global.getFloat` (a
 * ContentResolver binder round trip) plus one `registerContentObserver` **per call site**.
 * `remember` caches per call site, not globally, so the Settings page alone reached ~27
 * call sites through `slmPressable` and the shared components — roughly 54 binder calls on
 * the main thread during the first composition, which showed up as a perceptible stall
 * between tapping the gear and the page transition starting.
 *
 * One read and one observer per process turns every call site into a snapshot read.
 */
private object SlmReducedMotionCache {
    private val lock = Any()
    private val state = mutableStateOf(false)

    @Volatile
    private var started = false

    val value: Boolean get() = state.value

    fun ensureStarted(context: Context) {
        if (started) return
        synchronized(lock) {
            if (started) return
            started = true
            state.value = readReducedMotion(context)
            val resolver = context.contentResolver
            val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
            if (uri == null) return
            runCatching {
                resolver.registerContentObserver(
                    uri,
                    false,
                    object : ContentObserver(Handler(Looper.getMainLooper())) {
                        override fun onChange(selfChange: Boolean) {
                            state.value = readReducedMotion(context)
                        }
                    },
                )
            }
        }
    }
}

/**
 * Observes Android's system-wide "Remove animations" accessibility setting
 * (`ANIMATOR_DURATION_SCALE == 0`).
 *
 * Backed by [SlmReducedMotionCache], so the first call site in the process pays for the
 * ContentResolver read and the observer while every later one is a plain state read.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    // Idempotent, and a single volatile read once started.
    SlmReducedMotionCache.ensureStarted(context.applicationContext)
    return SlmReducedMotionCache.value
}

/**
 * Apple-style physical press feedback: replaces default Material gray Ripple with
 * spring-driven scale/alpha compression on the draw layer (zero recomposition per frame)
 * plus a crisp tactile tick.
 */
@Composable
fun Modifier.slmPressable(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    pressedAlpha: Float = 0.86f,
    haptic: Boolean = true,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier {
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val animSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.PressSpring)
    val pressProgress = animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = animSpec,
        label = "slmPress",
    )
    val view = LocalView.current
    return this
        .graphicsLayer {
            val p = pressProgress.value
            if (!reducedMotion) {
                val s = 1f + (pressedScale - 1f) * p
                scaleX = s
                scaleY = s
            }
            alpha = 1f + (pressedAlpha - 1f) * p
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
        ) {
            if (haptic) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            onClick()
        }
}
