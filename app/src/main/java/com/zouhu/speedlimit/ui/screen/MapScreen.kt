package com.zouhu.speedlimit.ui.screen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.AMap
import com.amap.api.maps.AMapOptions
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.UiSettings
import com.amap.api.maps.model.BitmapDescriptor
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.CameraPosition
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.Marker
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.NavigateArrow
import com.amap.api.maps.model.NavigateArrowOptions
import com.amap.api.maps.model.Polyline
import com.amap.api.maps.model.PolylineOptions
import com.zouhu.speedlimit.data.map.amap.AmapMapStyle
import com.zouhu.speedlimit.data.map.amap.AmapSdk
import com.zouhu.speedlimit.data.map.baidu.BaiduMappers
import com.zouhu.speedlimit.data.map.baidu.CoordUtil
import com.zouhu.speedlimit.data.nav.AmapNavRouteVisuals
import com.zouhu.speedlimit.data.nav.AmapNavSource
import com.zouhu.speedlimit.data.nav.NavCameraConfig
import com.zouhu.speedlimit.data.nav.NavMapOverlayState
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.domain.model.CameraInfo
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.domain.model.TrafficLightInfo
import com.zouhu.speedlimit.ui.component.MapBackdrop
import com.zouhu.speedlimit.ui.component.MiniLimitSign
import com.zouhu.speedlimit.ui.component.SettingsButton
import com.zouhu.speedlimit.ui.component.TrafficLightCapsule
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.LocalSlmDarkTheme
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

// Unified camera zoom for both home corner mini-map and expanded full-screen map:
// keeps road widths, POI density, labels, and car marker at 1:1 scale with zero LOD jump
// and avoids AMap's 30 fps animateCamera during normal expand/collapse transitions.
internal const val MAP_DEFAULT_ZOOM = 16.8f
private const val MAP_CAMERA_RESTORE_MS = 480L
private const val MAP_RECENTER_ANIM_MS = 450L
private const val HOME_SNAPSHOT_DELAY_MS = 80L
private const val PREVIEW_IDLE_ZOOM = 13f
private const val PREVIEW_FIT_LAYOUT_SETTLE_MS = 40L
private const val PREVIEW_TILE_FIRST_PROBE_DELAY_MS = 220L
private const val PREVIEW_TILE_CONFIRM_DELAY_MS = 220L
private const val PREVIEW_TILE_RETRY_DELAY_MS = 180L
private const val PREVIEW_TILE_PROBE_TIMEOUT_MS = 480L
private const val PREVIEW_TILE_SETTLE_TIMEOUT_MS = 3_200L
private const val PREVIEW_TILE_REQUIRED_CONFIRMATIONS = 2
private const val NAV_DRAG_RECENTER_MS = 6_000L
private const val NAV_DRIVING_TILT_DEG = AmapNavRouteVisuals.DEFAULT_DRIVING_TILT_DEG
private const val NAV_AUTO_DEFAULT_ZOOM = 18.2f
private const val NAV_OVERVIEW_GLIDE_MS = 520
private const val NAV_RECENTER_GLIDE_MS = 440
private val NavOverviewEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private const val AMAP_BOOST_RENDER_FPS = 120
private const val AMAP_HOME_MARKER_RENDER_FPS = 60
private const val AMAP_ADAPTIVE_RENDER_FPS = -1
private const val TOUCH_BOOST_IDLE_MS = 180L
private const val BROWSE_GESTURE_SETTLE_FALLBACK_MS = 280L
private const val STYLE_MODE_SWITCH_SETTLE_MS = 180L
private const val STYLE_CUSTOM_PAINT_SETTLE_MS = 70L
private const val HOME_CAMERA_ZOOM_EPS = 0.08f
private const val HOME_CAMERA_TILT_EPS = 0.5f
private const val HOME_CAMERA_BEARING_EPS = 1.0f
private const val HOME_CAMERA_POS_EPS_M = 25.0

internal fun shouldRestoreHomeCamera(
    currentZoom: Float,
    currentTilt: Float,
    currentBearing: Float,
    currentLat: Double?,
    currentLng: Double?,
    targetLat: Double?,
    targetLng: Double?,
    defaultZoom: Float = MAP_DEFAULT_ZOOM,
): Boolean {
    if (!currentZoom.isFinite() || abs(currentZoom - defaultZoom) > HOME_CAMERA_ZOOM_EPS) {
        return true
    }
    if (!currentTilt.isFinite() || abs(currentTilt) > HOME_CAMERA_TILT_EPS) {
        return true
    }
    val normBearing = ((currentBearing % 360f) + 360f) % 360f
    val bearingDiff = minOf(normBearing, 360f - normBearing)
    if (!currentBearing.isFinite() || bearingDiff > HOME_CAMERA_BEARING_EPS) {
        return true
    }
    if (currentLat != null && currentLng != null && targetLat != null && targetLng != null) {
        val distM = BaiduMappers.haversine(currentLat, currentLng, targetLat, targetLng)
        if (!distM.isFinite() || distM > HOME_CAMERA_POS_EPS_M) {
            return true
        }
    }
    return false
}

internal fun resolveDesiredTraffic(
    trafficEnabled: Boolean,
    interactive: Boolean,
    homeSettled: Boolean,
    navActive: Boolean,
    preview: Boolean,
    lastApplied: Boolean?,
): Boolean = when {
    navActive -> true
    preview -> false
    interactive -> trafficEnabled
    homeSettled -> false
    else -> lastApplied ?: false
}

/**
 * AMap SDK defaults to RENDERMODE_WHEN_DIRTY with a 40 fps gesture cap, 30 fps fling/animation
 * cap, and a hardcoded >= 16 ms Handler timer floor. Switching to RENDERMODE_CONTINUOUSLY ONLY
 * while a user is touching/dragging/flinging or an explicit camera animation is running lifts
 * that cap to the display's VSync cadence without spinning the GL thread when idle.
 */
internal fun shouldUseContinuousMapRender(
    touchActive: Boolean,
    cameraMoving: Boolean,
    cameraAnimating: Boolean,
    interactive: Boolean,
    navActive: Boolean,
    previewSettling: Boolean = false,
    styleSwitching: Boolean = false,
    drivingInterpolating: Boolean = false,
    browseMarkerInterpolating: Boolean = false,
): Boolean = cameraAnimating ||
    previewSettling ||
    styleSwitching ||
    (navActive && drivingInterpolating) ||
    (!navActive && browseMarkerInterpolating) ||
    ((interactive || navActive) && (touchActive || cameraMoving))

/**
 * Selects the continuous-render FPS cap: full 120 fps for gestures, camera animations, expanded
 * browse, and active navigation; 60 fps when ONLY the home corner mini-map blue dot and/or its
 * lockstep browse camera follow (CE-019 / CE-025) are gliding between GPS ticks so programmatic
 * `moveCamera` callbacks (`cameraMoving = true`) never oscillate the home mini-map to 120 fps.
 */
internal fun resolveContinuousRenderFps(
    touchActive: Boolean,
    cameraMoving: Boolean,
    cameraAnimating: Boolean,
    interactive: Boolean,
    navActive: Boolean,
    previewSettling: Boolean = false,
    styleSwitching: Boolean = false,
    drivingInterpolating: Boolean = false,
    browseMarkerInterpolating: Boolean = false,
): Int {
    val homeBrowseOnly = !interactive &&
        !navActive &&
        browseMarkerInterpolating &&
        !touchActive &&
        !cameraAnimating &&
        !previewSettling &&
        !styleSwitching &&
        !drivingInterpolating
    return if (homeBrowseOnly) AMAP_HOME_MARKER_RENDER_FPS else AMAP_BOOST_RENDER_FPS
}

/**
 * Pure gating policy for scheduling/committing Android 12+ `MapEdgeBlur` corner snapshots.
 * Suppresses repeated GL `getMapScreenShot` readbacks while the home mini-map browse camera is
 * actively moving, while guaranteeing clean restoration once settled, collapsed, resumed, or
 * returned from another page/background.
 */
internal fun shouldScheduleHomeEdgeSnapshot(
    active: Boolean,
    detail: Boolean,
    homeSettled: Boolean,
    navActive: Boolean,
    preview: Boolean,
    paused: Boolean,
    cameraMoving: Boolean,
    cameraAnimating: Boolean,
    browseCameraFollowing: Boolean,
    firstFrame: Boolean,
    hasPositionOrRevealed: Boolean,
): Boolean = active &&
    !detail &&
    homeSettled &&
    !navActive &&
    !preview &&
    !paused &&
    !cameraMoving &&
    !cameraAnimating &&
    !browseCameraFollowing &&
    firstFrame &&
    hasPositionOrRevealed

/**
 * The home corner mini-map already blends seamlessly into the background via zero-latency
 * `MapFeatherCurtains`, while Android 12+ `MapEdgeBlur` fades in independently via
 * `blurReadyAlpha` once its background snapshot finishes. Never block the map's initial reveal
 * on an async `getMapScreenShot` GL readback.
 */
internal fun isMapEdgeReady(
    sdkInt: Int,
    preview: Boolean,
    navActive: Boolean,
    loadStatic: Boolean,
    hasSnapshot: Boolean,
): Boolean = true

/**
 * Consumes an incrementing navigation recenter trigger exactly once so an earlier tap never
 * permanently overrides subsequent user map drags.
 */
internal fun shouldConsumeNavRecenterTrigger(
    currentKey: Int,
    lastHandledKey: Int,
): Boolean = currentKey > 0 && currentKey != lastHandledKey

@Composable
fun MapLayer(
    ak: String,
    latitude: Double,
    longitude: Double,
    hasPosition: Boolean,
    showStatic: Boolean,
    loadStatic: Boolean,
    homeScale: Float,
    progress: Animatable<Float, AnimationVector1D>,
    landscape: Boolean = false,
    homeSettled: Boolean = !loadStatic && !showStatic,
    follow: Boolean = false,
    accuracyM: Float = 0f,
    isMoving: Boolean = false,
    route: List<NavPoint> = emptyList(),
    fitRoute: Boolean = false,
    preview: Boolean = false,
    previewSessionKey: Int = 0,
    onPreviewReady: () -> Unit = {},
    resetKey: Int = 0,
    navActive: Boolean = false,
    navFullView: Boolean = false,
    navCameraHeight: String = NavCameraConfig.MODE_AUTO,
    navDrivingTiltDeg: Float = NAV_DRIVING_TILT_DEG,
    navCarPose: AmapNavSource.NavCarPose = AmapNavSource.NavCarPose(),
    navMapOverlay: NavMapOverlayState = NavMapOverlayState(),
    cameras: List<CameraInfo> = emptyList(),
    onFinishExitFullView: () -> Unit = {},
    onNavUserGesture: () -> Unit = {},
    darkMap: Boolean = LocalSlmDarkTheme.current,
    mapStyle: String = AmapMapStyle.STYLE_VELORA,
    trafficEnabled: Boolean = false,
    paused: Boolean = false,
    recenterKey: Int = 0,
    recenterZoomReset: Boolean = true,
    navRecenterKey: Int = 0,
    onNavBrowseChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val liveMap = AmapSdk.available
    val reducedMotion = rememberReducedMotion()
    var snapshot by remember { mutableStateOf<Bitmap?>(null) }
    var snapshotValid by remember { mutableStateOf(false) }
    var mapVisible by remember(preview) { mutableStateOf(preview) }
    val revealAlpha by animateFloatAsState(
        targetValue = if (mapVisible) 1f else 0f,
        animationSpec = tween(280),
        label = "mapRevealAlpha",
    )
    // Only render the frosted corner edge in settled home state; never pay RenderEffect
    // blur cost during expand/collapse transitions.
    val blurReadyTarget = if (homeSettled && snapshotValid && snapshot != null && !loadStatic) 1f else 0f
    val blurReadyAlpha by animateFloatAsState(
        targetValue = blurReadyTarget,
        animationSpec = if (blurReadyTarget > 0f && !reducedMotion) {
            tween(durationMillis = 180, easing = FastOutSlowInEasing)
        } else {
            snap()
        },
        label = "mapEdgeBlurReadyAlpha",
    )
    val snapshotImage = remember(snapshot) { snapshot?.asImageBitmap() }
    var styleCoverVisible by remember { mutableStateOf(false) }
    var styleCoverImage by remember { mutableStateOf<ImageBitmap?>(null) }
    val styleCoverAlphaState = animateFloatAsState(
        targetValue = if (styleCoverVisible) 1f else 0f,
        animationSpec = if (styleCoverVisible) {
            snap()
        } else {
            SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
        },
        label = "styleCoverAlpha",
    )
    val showStyleCover by remember {
        derivedStateOf {
            styleCoverVisible || styleCoverAlphaState.value > 0.001f
        }
    }

    LaunchedEffect(showStyleCover) {
        if (!showStyleCover) {
            styleCoverImage = null
        }
    }

    LaunchedEffect(hasPosition, mapVisible) {
        if (!mapVisible && !hasPosition) {
            snapshot = null
            snapshotValid = false
        }
    }

    Box(modifier.fillMaxSize().background(colors.mapBg)) {
        if (liveMap) {
            LiveAmapView(
                latitude = latitude,
                longitude = longitude,
                hasPosition = hasPosition,
                follow = follow,
                accuracyM = accuracyM,
                isMoving = isMoving,
                interactive = showStatic,
                detail = loadStatic,
                landscape = landscape,
                homeSettled = homeSettled,
                snapshotValid = snapshotValid,
                mapAlpha = if (preview) 1f else if (mapVisible) revealAlpha else 0.001f,
                edgeReady = isMapEdgeReady(
                    sdkInt = Build.VERSION.SDK_INT,
                    preview = preview,
                    navActive = navActive,
                    loadStatic = loadStatic,
                    hasSnapshot = snapshot != null,
                ),
                onSnapshot = { bitmap ->
                    if (mapVisible || hasPosition) {
                        snapshot = bitmap
                        snapshotValid = true
                    }
                },
                onSnapshotInvalidate = { snapshotValid = false },
                onRevealed = { mapVisible = true },
                onStyleCoverChange = { visible, frame ->
                    if (visible) {
                        styleCoverImage = frame
                        styleCoverVisible = true
                    } else {
                        styleCoverVisible = false
                    }
                },
                route = route,
                fitRoute = fitRoute,
                preview = preview,
                previewSessionKey = previewSessionKey,
                onPreviewReady = onPreviewReady,
                resetKey = resetKey,
                navActive = navActive,
                navFullView = navFullView,
                navCameraHeight = navCameraHeight,
                navDrivingTiltDeg = navDrivingTiltDeg,
                navCarPose = navCarPose,
                navMapOverlay = navMapOverlay,
                cameras = cameras,
                onFinishExitFullView = onFinishExitFullView,
                onNavUserGesture = onNavUserGesture,
                darkMap = darkMap,
                mapStyle = mapStyle,
                trafficEnabled = trafficEnabled,
                paused = paused,
                recenterKey = recenterKey,
                recenterZoomReset = recenterZoomReset,
                navRecenterKey = navRecenterKey,
                onNavBrowseChanged = onNavBrowseChanged,
                modifier = Modifier.fillMaxSize(),
            )
            // Frozen-frame / neutral veil covering TextureMapView during cross-mode two-phase
            // custom style switches so AMap's intermediate MAP_TYPE_NORMAL settle frames are
            // completely hidden while custom style reliability stays 100% intact.
            if (showStyleCover) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = styleCoverAlphaState.value }
                        .background(colors.mapBg),
                ) {
                    styleCoverImage?.let { img ->
                        Image(
                            bitmap = img,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val edgeImage = snapshotImage
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !showStatic &&
                !loadStatic &&
                mapVisible &&
                edgeImage != null &&
                blurReadyAlpha > 0.001f
            ) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(if (landscape) 0.50f else 0.38f)
                        .fillMaxHeight(if (landscape) 1f else 0.38f),
                ) {
                    MapEdgeBlur(progress, revealAlpha * blurReadyAlpha) {
                        SnapshotVisual(edgeImage, Modifier.fillMaxSize())
                    }
                }
            }
        } else {
            MapBackdrop(Modifier.fillMaxSize())
        }
    }
}

private val MapEdgeUnionMask: ImageBitmap by lazy {
    val size = 64
    val bitmap = createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val v = y / (size - 1f)
        for (x in 0 until size) {
            val u = x / (size - 1f)
            val tDiag = (u + (1f - v)) * 0.5f
            val aDiag = when {
                tDiag <= 0.14f -> 1f
                tDiag >= 0.60f -> 0f
                else -> 1f - (tDiag - 0.14f) / (0.60f - 0.14f)
            }
            val aHoriz = when {
                u <= 0.07f -> 1f
                u >= 0.48f -> 0f
                else -> 1f - (u - 0.07f) / (0.48f - 0.07f)
            }
            val a = (maxOf(aDiag, aHoriz).coerceIn(0f, 1f) * 255f).roundToInt()
            pixels[y * size + x] = a shl 24
        }
    }
    bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
    bitmap.asImageBitmap()
}

@Composable
private fun MapEdgeBlur(
    progress: Animatable<Float, AnimationVector1D>,
    revealFactor: Float = 1f,
    content: @Composable () -> Unit,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    Box(
        Modifier
            .fillMaxSize(0.25f)
            .graphicsLayer {
                val fade = (1f - progress.value).coerceIn(0f, 1f)
                alpha = (fade * fade * revealFactor).coerceIn(0f, 1f)
                scaleX = 4f
                scaleY = 4f
                transformOrigin = TransformOrigin(0f, 0f)
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .blur(1.75.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
            .drawWithContent {
                drawContent()
                drawImage(
                    image = MapEdgeUnionMask,
                    dstSize = IntSize(
                        size.width.roundToInt().coerceAtLeast(1),
                        size.height.roundToInt().coerceAtLeast(1),
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        content()
    }
}

@Composable
private fun SnapshotVisual(image: ImageBitmap, modifier: Modifier = Modifier) {
    Image(
        bitmap = image,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

@Composable
private fun LiveAmapView(
    latitude: Double,
    longitude: Double,
    hasPosition: Boolean,
    follow: Boolean,
    accuracyM: Float,
    isMoving: Boolean = false,
    interactive: Boolean,
    detail: Boolean,
    landscape: Boolean,
    homeSettled: Boolean,
    snapshotValid: Boolean,
    mapAlpha: Float,
    edgeReady: Boolean,
    onSnapshot: (Bitmap) -> Unit,
    onSnapshotInvalidate: () -> Unit,
    onRevealed: () -> Unit,
    onStyleCoverChange: (Boolean, ImageBitmap?) -> Unit = { _, _ -> },
    route: List<NavPoint> = emptyList(),
    fitRoute: Boolean = false,
    preview: Boolean = false,
    previewSessionKey: Int = 0,
    onPreviewReady: () -> Unit = {},
    resetKey: Int = 0,
    navActive: Boolean = false,
    navFullView: Boolean = false,
    navCameraHeight: String = NavCameraConfig.MODE_AUTO,
    navDrivingTiltDeg: Float = NAV_DRIVING_TILT_DEG,
    navCarPose: AmapNavSource.NavCarPose = AmapNavSource.NavCarPose(),
    navMapOverlay: NavMapOverlayState = NavMapOverlayState(),
    cameras: List<CameraInfo> = emptyList(),
    onFinishExitFullView: () -> Unit = {},
    onNavUserGesture: () -> Unit = {},
    darkMap: Boolean = false,
    mapStyle: String = AmapMapStyle.STYLE_VELORA,
    trafficEnabled: Boolean = false,
    paused: Boolean = false,
    recenterKey: Int = 0,
    recenterZoomReset: Boolean = true,
    navRecenterKey: Int = 0,
    onNavBrowseChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalSlmColors.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val currentOnSnapshot by rememberUpdatedState(onSnapshot)
    val currentOnSnapshotInvalidate by rememberUpdatedState(onSnapshotInvalidate)
    val currentOnRevealed by rememberUpdatedState(onRevealed)
    val currentOnFinishExitFullView by rememberUpdatedState(onFinishExitFullView)
    val currentOnNavUserGesture by rememberUpdatedState(onNavUserGesture)
    val currentOnNavBrowseChanged by rememberUpdatedState(onNavBrowseChanged)
    val currentOnPreviewReady by rememberUpdatedState(onPreviewReady)
    val currentOnStyleCoverChange by rememberUpdatedState(onStyleCoverChange)
    val fullViewNow by rememberUpdatedState(navFullView)
    val navActiveNow by rememberUpdatedState(navActive)
    val navCameraHeightNow by rememberUpdatedState(navCameraHeight)
    val navDrivingTiltDegNow by rememberUpdatedState(navDrivingTiltDeg)
    val interactiveNow by rememberUpdatedState(interactive)
    val detailNow by rememberUpdatedState(detail)
    val landscapeNow by rememberUpdatedState(landscape)
    val homeSettledNow by rememberUpdatedState(homeSettled)
    val snapshotValidNow by rememberUpdatedState(snapshotValid)
    val previewNow by rememberUpdatedState(preview)
    val darkMapNow by rememberUpdatedState(darkMap)
    val mapStyleNow by rememberUpdatedState(mapStyle)
    val trafficEnabledNow by rememberUpdatedState(trafficEnabled)
    val pausedNow by rememberUpdatedState(paused)

    val markerIcon = remember(colors.mint) {
        BitmapDescriptorFactory.fromBitmap(locationDot(context, colors.mint.toArgb()))
    }
    val navCarPuckIcon = remember {
        BitmapDescriptorFactory.fromBitmap(navCarPuckBitmap(context))
    }
    val navCompassIcon = remember(darkMap) {
        BitmapDescriptorFactory.fromBitmap(navCompassRingBitmap(context, darkMap = darkMap))
    }
    val navRouteTextures = remember {
        listOf(
            // 0 = UNKNOWN (accent blue)
            BitmapDescriptorFactory.fromBitmap(
                navRouteStripBitmap(fillColor = 0xFF1A85FF.toInt(), borderColor = 0xFF0F5BB5.toInt(), withChevron = true),
            ),
            // 1 = SMOOTH (green)
            BitmapDescriptorFactory.fromBitmap(
                navRouteStripBitmap(fillColor = 0xFF1EC66C.toInt(), borderColor = 0xFF118B49.toInt(), withChevron = true),
            ),
            // 2 = SLOW (amber)
            BitmapDescriptorFactory.fromBitmap(
                navRouteStripBitmap(fillColor = 0xFFF5A623.toInt(), borderColor = 0xFFBA740B.toInt(), withChevron = true),
            ),
            // 3 = JAM (red)
            BitmapDescriptorFactory.fromBitmap(
                navRouteStripBitmap(fillColor = 0xFFEB4537.toInt(), borderColor = 0xFFAE2519.toInt(), withChevron = true),
            ),
            // 4 = VERY_JAM (deep crimson)
            BitmapDescriptorFactory.fromBitmap(
                navRouteStripBitmap(fillColor = 0xFFA61B2A.toInt(), borderColor = 0xFF6E0F19.toInt(), withChevron = true),
            ),
        )
    }
    val navPassedRouteTexture = remember(darkMap) {
        val fill = if (darkMap) 0xFF47505E.toInt() else 0xFFB8C2CE.toInt()
        val border = if (darkMap) 0xFF333A46.toInt() else 0xFF94A0B0.toInt()
        BitmapDescriptorFactory.fromBitmap(
            navRouteStripBitmap(fillColor = fill, borderColor = border, withChevron = false),
        )
    }
    val endMarkerIcon = remember(colors.red) {
        BitmapDescriptorFactory.fromBitmap(destinationDot(context, colors.red.toArgb()))
    }
    val cameraPinCache = remember(colors.red) { mutableMapOf<Int?, BitmapDescriptor>() }
    val mapHolder = remember { arrayOfNulls<TextureMapView>(1) }
    val markerHolder = remember { arrayOfNulls<Marker>(1) }
    val compassMarkerHolder = remember { arrayOfNulls<Marker>(1) }
    val endMarkerHolder = remember { arrayOfNulls<Marker>(1) }
    val cameraMarkers = remember { mutableListOf<Marker>() }
    val routeHolder = remember { arrayOfNulls<Polyline>(1) }
    val turnArrowHolder = remember { arrayOfNulls<NavigateArrow>(1) }
    val previewRouteWidth = remember { (9f * context.resources.displayMetrics.density).coerceAtLeast(8f) }
    val navRouteWidth = remember { (16f * context.resources.displayMetrics.density).coerceAtLeast(14f) }
    val pendingSnapshot = remember { arrayOfNulls<Runnable>(1) }
    val snapshotGeneration = remember { AtomicInteger(0) }
    val fpsBoostGen = remember { AtomicInteger(0) }
    val touchIdleGen = remember { AtomicInteger(0) }
    val firstFrameSeen = remember { AtomicBoolean(false) }
    val firstFrameNow = remember { AtomicBoolean(false) }
    val hasPositionNow = remember { AtomicBoolean(false) }
    val cameraMoving = remember { AtomicBoolean(false) }
    val touchActive = remember { AtomicBoolean(false) }
    val cameraAnimating = remember { AtomicBoolean(false) }
    val previewSettling = remember { AtomicBoolean(false) }
    val styleSwitching = remember { AtomicBoolean(false) }
    val navCameraTransitioning = remember { AtomicBoolean(false) }
    val drivingInterpolating = remember { AtomicBoolean(false) }
    val browseMarkerInterpolating = remember { AtomicBoolean(false) }
    val browseSmoother = remember { BrowseCarMarkerSmoother() }
    val browseCameraFollower = remember { BrowseMapCameraFollower() }
    val lastSubmittedBrowseTarget = remember { arrayOfNulls<BrowseMarkerPoint>(1) }
    val lastBrowseCameraTarget = remember { arrayOfNulls<LatLng>(1) }
    val browseTouchDownX = remember { floatArrayOf(0f) }
    val browseTouchDownY = remember { floatArrayOf(0f) }
    val browseTouchMultiPointer = remember { booleanArrayOf(false) }
    val browseTouchPanned = remember { booleanArrayOf(false) }
    val browseTouchSlopPx = remember(context) {
        ViewConfiguration.get(context).scaledTouchSlop.toFloat().coerceAtLeast(12f)
    }
    val browseSettleGen = remember { AtomicInteger(0) }
    val continuousRenderActive = remember { AtomicBoolean(false) }
    val appliedContinuousFps = remember { intArrayOf(AMAP_ADAPTIVE_RENDER_FPS) }
    val revealedPreviewSession = remember { intArrayOf(-1) }
    val navDetachedFlag = remember { booleanArrayOf(false) }
    val dragGen = remember { intArrayOf(0) }
    val lastHandledNavRecenterKey = remember { intArrayOf(0) }
    val lastHandledAutoRecenterTick = remember { intArrayOf(0) }
    val lastAppliedNavActive = remember { booleanArrayOf(false) }
    val lastAppliedNavFullView = remember { booleanArrayOf(false) }
    val lastAppliedNavCamHeight = remember { arrayOf(navCameraHeight) }
    val lastAppliedNavTilt = remember { floatArrayOf(navDrivingTiltDeg) }
    val navVisualPose = remember { arrayOfNulls<AmapNavRouteVisuals.DrivingPoseSample>(1) }
    val navInterpFrom = remember { arrayOfNulls<AmapNavRouteVisuals.DrivingPoseSample>(1) }
    val navInterpTo = remember { arrayOfNulls<AmapNavRouteVisuals.DrivingPoseSample>(1) }
    val navInterpStartNs = remember { longArrayOf(0L) }
    val navInterpDurationNs = remember { longArrayOf(0L) }
    val lastNavPoseTickMs = remember { longArrayOf(0L) }
    val navPassedFrom = remember { floatArrayOf(-1f) }
    val navPassedTo = remember { floatArrayOf(-1f) }
    val lastCameraBearing = remember { floatArrayOf(0f) }
    val latestNavCarPose by rememberUpdatedState(navCarPose)
    val latestNavMapOverlay by rememberUpdatedState(navMapOverlay)
    val latestLat by rememberUpdatedState(latitude)
    val latestLng by rememberUpdatedState(longitude)
    val latestRoute by rememberUpdatedState(route)
    val reducedMotionNow by rememberUpdatedState(rememberReducedMotion())
    val lastInteractiveApplied = remember { arrayOfNulls<Boolean>(1) }
    val lastTrafficApplied = remember { arrayOfNulls<Boolean>(1) }
    val lastBuildingsApplied = remember { arrayOfNulls<Boolean>(1) }
    val lastAppliedStyle = remember { arrayOfNulls<AmapMapStyle.ResolvedStyle>(1) }
    val lastMarkerTarget = remember { arrayOfNulls<LatLng>(1) }
    val lastMarkerNavMode = remember { arrayOfNulls<Boolean>(1) }
    val lastMarkerAngle = remember { floatArrayOf(Float.NaN) }
    val lastCompassAngle = remember { floatArrayOf(Float.NaN) }
    val lastCompassDark = remember { arrayOfNulls<Boolean>(1) }
    val lastRouteStyleKey = remember { arrayOf("") }
    val lastRoutePointsCount = remember { intArrayOf(0) }
    val lastPassedApplied = remember { floatArrayOf(-1f) }
    val lastTurnArrowRendered = remember { arrayOfNulls<List<NavPoint>>(1) }
    val lastTurnArrowDark = remember { arrayOfNulls<Boolean>(1) }
    val lastCameraSignature = remember { arrayOf("") }
    var autoNavRecenterTick by remember { mutableIntStateOf(0) }
    var drivingLoopActive by remember { mutableStateOf(false) }
    var browseLoopActive by remember { mutableStateOf(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val active = remember { booleanArrayOf(true) }
    val mapResumed = remember { AtomicBoolean(false) }
    var firstFrame by remember { mutableStateOf(false) }
    var revealStarted by remember { mutableStateOf(false) }
    var initialCameraSet by remember { mutableStateOf(false) }
    var detailTransitionInitialized by remember { mutableStateOf(false) }
    var orientationInitialized by remember { mutableStateOf(false) }
    var mapSize by remember { mutableStateOf(IntSize.Zero) }
    val createdView = remember { arrayOfNulls<TextureMapView>(1) }
    val mapDestroyed = remember { AtomicBoolean(false) }

    fun setNavDetached(detached: Boolean) {
        if (navDetachedFlag[0] != detached) {
            navDetachedFlag[0] = detached
            currentOnNavBrowseChanged(detached)
        }
    }

    fun resolveNavZoom(): Float =
        NavCameraConfig.fixedZoomFor(navCameraHeightNow) ?: NAV_AUTO_DEFAULT_ZOOM

    fun syncRenderMode(aMap: AMap?) {
        if (aMap == null || !active[0]) return
        val touch = touchActive.get()
        val camMoving = cameraMoving.get()
        val camAnim = cameraAnimating.get()
        val prevSettle = previewSettling.get()
        val styleSwitch = styleSwitching.get()
        val driveInterp = drivingInterpolating.get()
        val browseInterp = browseMarkerInterpolating.get()
        val wantContinuous = shouldUseContinuousMapRender(
            touchActive = touch,
            cameraMoving = camMoving,
            cameraAnimating = camAnim,
            interactive = interactiveNow,
            navActive = navActiveNow,
            previewSettling = prevSettle,
            styleSwitching = styleSwitch,
            drivingInterpolating = driveInterp,
            browseMarkerInterpolating = browseInterp,
        )
        if (wantContinuous) {
            val targetFps = resolveContinuousRenderFps(
                touchActive = touch,
                cameraMoving = camMoving,
                cameraAnimating = camAnim,
                interactive = interactiveNow,
                navActive = navActiveNow,
                previewSettling = prevSettle,
                styleSwitching = styleSwitch,
                drivingInterpolating = driveInterp,
                browseMarkerInterpolating = browseInterp,
            )
            val enteredContinuous = continuousRenderActive.compareAndSet(false, true)
            if (enteredContinuous || appliedContinuousFps[0] != targetFps) {
                runCatching {
                    aMap.setRenderFps(targetFps)
                    appliedContinuousFps[0] = targetFps
                    if (enteredContinuous) {
                        aMap.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY)
                    }
                }
            }
        } else if (continuousRenderActive.compareAndSet(true, false)) {
            appliedContinuousFps[0] = AMAP_ADAPTIVE_RENDER_FPS
            runCatching {
                aMap.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY)
                aMap.setRenderFps(AMAP_ADAPTIVE_RENDER_FPS)
                // Kick GLMapRender's WHEN_DIRTY tick counter so tiles arriving right after
                // an animation or gesture settle paint without requiring another touch.
                aMap.runOnDrawFrame()
            }
        }
    }

    fun finishCameraAnimationBoost(aMap: AMap?, gen: Int, onSettled: (() -> Unit)? = null) {
        if (gen == fpsBoostGen.get()) {
            cameraAnimating.set(false)
            syncRenderMode(aMap)
            onSettled?.invoke()
        }
    }

    fun resolveDrivingCameraPose(
        carLat: Double,
        carLng: Double,
        bearingDeg: Float,
    ): AmapNavRouteVisuals.CameraPose {
        val zoom = resolveNavZoom()
        val effectiveTilt = navDrivingTiltDegNow.coerceIn(0f, 74f)
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val viewportHeightDp = if (mapSize.height > 0) {
            mapSize.height / density
        } else {
            context.resources.displayMetrics.heightPixels / density
        }
        val normBearing = AmapNavRouteVisuals.normalizeBearing(bearingDeg)
        val lookaheadTarget = AmapNavRouteVisuals.computeDrivingCameraTarget(
            carLat = carLat,
            carLng = carLng,
            zoom = zoom,
            bearingDeg = normBearing,
            viewportHeightDp = viewportHeightDp,
            tiltDeg = effectiveTilt,
        )
        return AmapNavRouteVisuals.CameraPose(
            lat = lookaheadTarget.lat,
            lng = lookaheadTarget.lng,
            zoom = zoom,
            tilt = effectiveTilt,
            bearing = normBearing,
        )
    }

    fun syncNavMarkerAngles(cameraBearing: Float) {
        if (!navActiveNow || !cameraBearing.isFinite()) return
        val carBearing = navVisualPose[0]?.bearing
            ?: latestNavCarPose.takeIf { it.valid }?.bearing
        if (carBearing != null && carBearing.isFinite()) {
            val carAngle = AmapNavRouteVisuals.toAmapScreenMarkerAngle(carBearing, cameraBearing)
            markerHolder[0]?.let { marker ->
                if (!lastMarkerAngle[0].isFinite() || abs(carAngle - lastMarkerAngle[0]) >= 0.1f) {
                    marker.rotateAngle = carAngle
                    lastMarkerAngle[0] = carAngle
                }
            }
        }
        val compassAngle = AmapNavRouteVisuals.toAmapScreenMarkerAngle(0f, cameraBearing)
        compassMarkerHolder[0]?.let { compass ->
            if (!lastCompassAngle[0].isFinite() || abs(compassAngle - lastCompassAngle[0]) >= 0.1f) {
                compass.rotateAngle = compassAngle
                lastCompassAngle[0] = compassAngle
            }
        }
    }

    fun applyNavMarkers(
        pose: AmapNavRouteVisuals.DrivingPoseSample,
        cameraBearing: Float,
    ) {
        val pos = LatLng(pose.lat, pose.lng)
        val carAngle = AmapNavRouteVisuals.toAmapScreenMarkerAngle(pose.bearing, cameraBearing)
        val compassAngle = AmapNavRouteVisuals.toAmapScreenMarkerAngle(0f, cameraBearing)
        markerHolder[0]?.let { marker ->
            marker.position = pos
            if (!lastMarkerAngle[0].isFinite() || abs(carAngle - lastMarkerAngle[0]) >= 0.1f) {
                marker.rotateAngle = carAngle
                lastMarkerAngle[0] = carAngle
            }
            lastMarkerTarget[0] = pos
        }
        compassMarkerHolder[0]?.let { compass ->
            compass.position = pos
            if (!lastCompassAngle[0].isFinite() || abs(compassAngle - lastCompassAngle[0]) >= 0.1f) {
                compass.rotateAngle = compassAngle
                lastCompassAngle[0] = compassAngle
            }
        }
    }

    /**
     * Cinematic VSync-driven camera glide using exponential zoom-coupled center interpolation
     * (`2^(-z)`): eliminates mid-flight empty-suburb blank frames and 22% anchor teleport jumps
     * when toggling between 3D car-follow and 2D route Overview.
     */
    suspend fun glideCameraTo(
        aMap: AMap,
        endPoseProvider: () -> AmapNavRouteVisuals.CameraPose,
        durationMs: Int,
        entering3d: Boolean,
        shouldContinue: () -> Boolean,
    ) {
        val startCam = runCatching { aMap.cameraPosition }.getOrNull()
        val startTarget = startCam?.target
        if (reducedMotionNow || startCam == null || startTarget == null || durationMs <= 0) {
            val endPose = endPoseProvider()
            runCatching {
                aMap.stopAnimation()
                aMap.moveCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition(
                            LatLng(endPose.lat, endPose.lng),
                            endPose.zoom,
                            endPose.tilt,
                            endPose.bearing,
                        ),
                    ),
                )
                aMap.runOnDrawFrame()
            }
            lastCameraBearing[0] = endPose.bearing
            syncNavMarkerAngles(endPose.bearing)
            return
        }
        val startPose = AmapNavRouteVisuals.CameraPose(
            lat = startTarget.latitude,
            lng = startTarget.longitude,
            zoom = startCam.zoom,
            tilt = startCam.tilt,
            bearing = startCam.bearing,
        )
        val gen = fpsBoostGen.incrementAndGet()
        cameraAnimating.set(true)
        syncRenderMode(aMap)
        runCatching { aMap.stopAnimation() }
        val anim = Animatable(0f)
        try {
            anim.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = durationMs,
                    easing = NavOverviewEasing,
                ),
            ) {
                if (!shouldContinue()) {
                    throw kotlinx.coroutines.CancellationException("camera glide yielded")
                }
                val liveEndPose = endPoseProvider()
                val frame = AmapNavRouteVisuals.interpolateCameraGlide(
                    start = startPose,
                    end = liveEndPose,
                    fraction = value,
                    entering3d = entering3d,
                )
                runCatching {
                    aMap.moveCamera(
                        CameraUpdateFactory.newCameraPosition(
                            CameraPosition(
                                LatLng(frame.lat, frame.lng),
                                frame.zoom,
                                frame.tilt,
                                frame.bearing,
                            ),
                        ),
                    )
                }
                lastCameraBearing[0] = frame.bearing
                syncNavMarkerAngles(frame.bearing)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            if (!currentCoroutineContext().isActive) throw e
        } finally {
            finishCameraAnimationBoost(aMap, gen)
        }
    }

    // Temporarily lift AMap's 30/40 fps + 16 ms Handler throttle to VSync continuous rendering
    // only while an explicit camera animation runs, then immediately return to idle power saving.
    fun animateCameraSmooth(
        aMap: AMap,
        update: com.amap.api.maps.CameraUpdate,
        durationMs: Long,
        stopFirst: Boolean = false,
        onSettled: (() -> Unit)? = null,
    ) {
        val gen = fpsBoostGen.incrementAndGet()
        val settled = AtomicBoolean(false)
        fun complete() {
            if (settled.compareAndSet(false, true)) {
                finishCameraAnimationBoost(aMap, gen, onSettled)
            }
        }
        cameraAnimating.set(true)
        syncRenderMode(aMap)
        if (stopFirst) {
            runCatching { aMap.stopAnimation() }
        }
        runCatching {
            aMap.animateCamera(
                update,
                durationMs,
                object : AMap.CancelableCallback {
                    override fun onFinish() = complete()
                    override fun onCancel() = complete()
                },
            )
        }.onFailure {
            complete()
            return
        }
        mainHandler.postDelayed({ complete() }, durationMs + 260L)
    }

    fun destroyMapOnce(view: TextureMapView) {
        if (mapDestroyed.compareAndSet(false, true)) {
            NavTrace.log("AMAP_VIEW", "destroy id=${System.identityHashCode(view)}")
            touchActive.set(false)
            cameraMoving.set(false)
            cameraAnimating.set(false)
            previewSettling.set(false)
            styleSwitching.set(false)
            drivingInterpolating.set(false)
            drivingLoopActive = false
            browseMarkerInterpolating.set(false)
            browseLoopActive = false
            browseSmoother.reset()
            browseCameraFollower.reset()
            lastSubmittedBrowseTarget[0] = null
            lastBrowseCameraTarget[0] = null
            browseSettleGen.incrementAndGet()
            navVisualPose[0] = null
            navInterpFrom[0] = null
            navInterpTo[0] = null
            continuousRenderActive.set(false)
            appliedContinuousFps[0] = AMAP_ADAPTIVE_RENDER_FPS
            runCatching {
                view.map?.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY)
                view.map?.setRenderFps(AMAP_ADAPTIVE_RENDER_FPS)
                markerHolder[0]?.remove()
                markerHolder[0] = null
                lastMarkerTarget[0] = null
                lastMarkerNavMode[0] = null
                lastMarkerAngle[0] = Float.NaN
                compassMarkerHolder[0]?.remove()
                compassMarkerHolder[0] = null
                lastCompassAngle[0] = Float.NaN
                lastCompassDark[0] = null
                endMarkerHolder[0]?.remove()
                endMarkerHolder[0] = null
                cameraMarkers.forEach { it.remove() }
                cameraMarkers.clear()
                cameraPinCache.clear()
                routeHolder[0]?.remove()
                routeHolder[0] = null
                turnArrowHolder[0]?.remove()
                turnArrowHolder[0] = null
                lastTurnArrowRendered[0] = null
                lastTurnArrowDark[0] = null
                if (mapResumed.compareAndSet(true, false)) {
                    view.onPause()
                }
                view.onDestroy()
            }
        }
    }

    val deliverSnapshot: (Bitmap, Int, Boolean) -> Unit = { bitmap, generation, captureLandscape ->
        scope.launch(Dispatchers.Default) {
            val source = if (bitmap.config == Bitmap.Config.HARDWARE) {
                runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: bitmap
            } else {
                bitmap
            }
            // Crop to the exact visible corner sub-region of the translated 1:1 map so
            // MapEdgeBlur aligns pixel-for-pixel at minimal RenderEffect resolution.
            val left = (source.width * if (captureLandscape) 0.25f else 0.31f)
                .roundToInt()
                .coerceIn(0, (source.width - 1).coerceAtLeast(0))
            val top = (source.height * if (captureLandscape) 0f else 0.31f)
                .roundToInt()
                .coerceIn(0, (source.height - 1).coerceAtLeast(0))
            val cropW = (source.width * if (captureLandscape) 0.50f else 0.38f)
                .roundToInt()
                .coerceIn(1, (source.width - left).coerceAtLeast(1))
            val cropH = (source.height * if (captureLandscape) 1f else 0.38f)
                .roundToInt()
                .coerceIn(1, (source.height - top).coerceAtLeast(1))
            val cropped = runCatching { Bitmap.createBitmap(source, left, top, cropW, cropH) }
                .getOrNull() ?: source
            val width = (cropped.width / 4).coerceAtLeast(1)
            val height = (cropped.height / 4).coerceAtLeast(1)
            val scaled = runCatching { cropped.scale(width, height) }.getOrNull()
            withContext(Dispatchers.Main) {
                if (shouldScheduleHomeEdgeSnapshot(
                        active = active[0],
                        detail = detailNow,
                        homeSettled = homeSettledNow,
                        navActive = navActiveNow,
                        preview = previewNow,
                        paused = pausedNow,
                        cameraMoving = cameraMoving.get(),
                        cameraAnimating = cameraAnimating.get(),
                        browseCameraFollowing = browseMarkerInterpolating.get() && browseCameraFollower.canDriveCamera,
                        firstFrame = firstFrameNow.get(),
                        hasPositionOrRevealed = hasPositionNow.get() || revealStarted,
                    ) &&
                    captureLandscape == landscapeNow &&
                    generation == snapshotGeneration.get() &&
                    scaled != null
                ) {
                    currentOnSnapshot(scaled)
                }
            }
        }
    }

    val invalidateSnapshot: (TextureMapView?) -> Unit = { view ->
        pendingSnapshot[0]?.let { view?.removeCallbacks(it) }
        pendingSnapshot[0] = null
        snapshotGeneration.incrementAndGet()
        currentOnSnapshotInvalidate()
    }

    val scheduleSnapshot: (TextureMapView, Long) -> Unit = { view, delayMs ->
        pendingSnapshot[0]?.let { view.removeCallbacks(it) }
        pendingSnapshot[0] = null
        if (shouldScheduleHomeEdgeSnapshot(
                active = active[0],
                detail = detailNow,
                homeSettled = homeSettledNow,
                navActive = navActiveNow,
                preview = previewNow,
                paused = pausedNow,
                cameraMoving = cameraMoving.get(),
                cameraAnimating = cameraAnimating.get(),
                browseCameraFollowing = browseMarkerInterpolating.get() && browseCameraFollower.canDriveCamera,
                firstFrame = firstFrameNow.get(),
                hasPositionOrRevealed = hasPositionNow.get() || revealStarted,
            )
        ) {
            val generation = snapshotGeneration.incrementAndGet()
            val captureLandscape = landscapeNow
            val runnable = Runnable {
                pendingSnapshot[0] = null
                if (shouldScheduleHomeEdgeSnapshot(
                        active = active[0],
                        detail = detailNow,
                        homeSettled = homeSettledNow,
                        navActive = navActiveNow,
                        preview = previewNow,
                        paused = pausedNow,
                        cameraMoving = cameraMoving.get(),
                        cameraAnimating = cameraAnimating.get(),
                        browseCameraFollowing = browseMarkerInterpolating.get() && browseCameraFollower.canDriveCamera,
                        firstFrame = firstFrameNow.get(),
                        hasPositionOrRevealed = hasPositionNow.get() || revealStarted,
                    )
                ) {
                    runCatching {
                        view.map?.getMapScreenShot(object : AMap.OnMapScreenShotListener {
                            override fun onMapScreenShot(bitmap: Bitmap?) {
                                if (bitmap != null) deliverSnapshot(bitmap, generation, captureLandscape)
                            }

                            override fun onMapScreenShot(bitmap: Bitmap?, status: Int) {
                                if (bitmap != null) deliverSnapshot(bitmap, generation, captureLandscape)
                            }
                        })
                    }
                }
            }
            pendingSnapshot[0] = runnable
            view.postDelayed(runnable, delayMs)
        }
    }

    fun currentCameraTarget(aMap: AMap?): BrowseMarkerPoint? {
        val target = runCatching { aMap?.cameraPosition?.target }.getOrNull() ?: return null
        if (!target.latitude.isFinite() || !target.longitude.isFinite()) return null
        return BrowseMarkerPoint(target.latitude, target.longitude)
    }

    fun currentBrowseDisplayPoint(): BrowseMarkerPoint? =
        browseSmoother.current
            ?: mapTargetGcj02(latestLat, latestLng)?.let { BrowseMarkerPoint(it.latitude, it.longitude) }

    fun applyBrowseCameraCenter(
        aMap: AMap?,
        center: BrowseMarkerPoint,
        kickDrawFrame: Boolean,
    ) {
        if (aMap == null || !active[0]) return
        val pos = LatLng(center.lat, center.lng)
        val prev = lastBrowseCameraTarget[0]
        if (prev != null && abs(prev.latitude - pos.latitude) < 1e-7 && abs(prev.longitude - pos.longitude) < 1e-7) {
            return
        }
        if (!detailNow && (snapshotValidNow || pendingSnapshot[0] != null)) {
            invalidateSnapshot(mapHolder[0])
        }
        lastBrowseCameraTarget[0] = pos
        runCatching {
            aMap.moveCamera(CameraUpdateFactory.newLatLng(pos))
            if (kickDrawFrame) {
                aMap.runOnDrawFrame()
            }
        }
    }

    fun handleBrowseCameraAction(aMap: AMap?, action: BrowseCameraAction) {
        val needLoop = browseSmoother.isAnimating || browseCameraFollower.isConverging
        when (action) {
            is BrowseCameraAction.Snap -> {
                applyBrowseCameraCenter(aMap, action.target, kickDrawFrame = !needLoop)
            }
            BrowseCameraAction.Converge -> Unit
            BrowseCameraAction.Follow -> {
                if (!needLoop) {
                    val displayPt = currentBrowseDisplayPoint()
                    if (displayPt != null) {
                        browseCameraFollower.sampleAt(SystemClock.elapsedRealtime(), displayPt)?.let { camPt ->
                            applyBrowseCameraCenter(aMap, camPt, kickDrawFrame = true)
                        }
                    }
                }
            }
            BrowseCameraAction.None -> Unit
        }
        if (needLoop) {
            if (browseMarkerInterpolating.compareAndSet(false, true)) {
                syncRenderMode(aMap)
            }
            if (!browseLoopActive) {
                browseLoopActive = true
            }
        } else {
            browseMarkerInterpolating.set(false)
            browseLoopActive = false
            syncRenderMode(aMap)
            val view = mapHolder[0]
            if (view != null && !snapshotValidNow) {
                scheduleSnapshot(view, HOME_SNAPSHOT_DELAY_MS)
            }
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            val view = mapHolder[0] ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_START -> runCatching {
                    if (!pausedNow && mapResumed.compareAndSet(false, true)) {
                        // AMap's native onResume() resets renderMode to WHEN_DIRTY; keep our flag synced.
                        continuousRenderActive.set(false)
                        appliedContinuousFps[0] = AMAP_ADAPTIVE_RENDER_FPS
                        view.onResume()
                        syncRenderMode(view.map)
                        view.map?.runOnDrawFrame()
                        if (!snapshotValidNow) {
                            scheduleSnapshot(view, HOME_SNAPSHOT_DELAY_MS)
                        }
                    }
                }
                Lifecycle.Event.ON_STOP -> runCatching {
                    touchActive.set(false)
                    cameraMoving.set(false)
                    cameraAnimating.set(false)
                    previewSettling.set(false)
                    styleSwitching.set(false)
                    drivingInterpolating.set(false)
                    drivingLoopActive = false
                    browseMarkerInterpolating.set(false)
                    browseLoopActive = false
                    browseSmoother.reset()
                    browseCameraFollower.onPaused()
                    lastSubmittedBrowseTarget[0] = null
                    lastBrowseCameraTarget[0] = null
                    browseSettleGen.incrementAndGet()
                    invalidateSnapshot(view)
                    continuousRenderActive.set(false)
                    appliedContinuousFps[0] = AMAP_ADAPTIVE_RENDER_FPS
                    view.map?.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY)
                    view.map?.setRenderFps(AMAP_ADAPTIVE_RENDER_FPS)
                    view.map?.runOnDrawFrame()
                    if (mapResumed.compareAndSet(true, false)) {
                        view.onPause()
                    }
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            active[0] = false
            dragGen[0]++
            mainHandler.removeCallbacksAndMessages(null)
            pendingSnapshot[0]?.let { runnable -> mapHolder[0]?.removeCallbacks(runnable) }
            pendingSnapshot[0] = null
            mapHolder[0]?.let { destroyMapOnce(it) }
            mapHolder[0] = null
            createdView[0] = null
        }
    }

    // Pause the underlying map while a foreground modal (e.g. route-preview search) hosts its
    // own TextureMapView so two GLMapEngines do not contend for EGL or NetworkProxyManager.
    LaunchedEffect(paused) {
        val view = mapHolder[0] ?: return@LaunchedEffect
        if (paused) {
            touchActive.set(false)
            cameraMoving.set(false)
            cameraAnimating.set(false)
            previewSettling.set(false)
            styleSwitching.set(false)
            drivingInterpolating.set(false)
            drivingLoopActive = false
            browseMarkerInterpolating.set(false)
            browseLoopActive = false
            browseSmoother.reset()
            browseCameraFollower.onPaused()
            lastSubmittedBrowseTarget[0] = null
            lastBrowseCameraTarget[0] = null
            browseSettleGen.incrementAndGet()
            invalidateSnapshot(view)
            continuousRenderActive.set(false)
            appliedContinuousFps[0] = AMAP_ADAPTIVE_RENDER_FPS
            runCatching {
                view.map?.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY)
                view.map?.setRenderFps(AMAP_ADAPTIVE_RENDER_FPS)
                view.map?.runOnDrawFrame()
                if (mapResumed.compareAndSet(true, false)) {
                    view.onPause()
                }
            }
        } else if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            runCatching {
                if (mapResumed.compareAndSet(false, true)) {
                    continuousRenderActive.set(false)
                    appliedContinuousFps[0] = AMAP_ADAPTIVE_RENDER_FPS
                    view.onResume()
                    syncRenderMode(view.map)
                    view.map?.runOnDrawFrame()
                    if (!snapshotValidNow) {
                        scheduleSnapshot(view, HOME_SNAPSHOT_DELAY_MS)
                    }
                }
            }
        }
    }

    LaunchedEffect(firstFrame, hasPosition, edgeReady) {
        if (firstFrame && hasPosition && edgeReady && !revealStarted) {
            revealStarted = true
            currentOnRevealed()
            mapHolder[0]?.let { scheduleSnapshot(it, HOME_SNAPSHOT_DELAY_MS) }
        }
    }

    LaunchedEffect(firstFrame, hasPosition) {
        if (firstFrame && hasPosition && !revealStarted) {
            delay(800)
            if (!revealStarted) {
                revealStarted = true
                currentOnRevealed()
                mapHolder[0]?.let { scheduleSnapshot(it, HOME_SNAPSHOT_DELAY_MS) }
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(1_200)
        firstFrameNow.set(true)
        firstFrame = true
    }

    // First fix: park camera immediately at unified zoom for both home and expanded views.
    LaunchedEffect(hasPosition, detail, navActive) {
        if (!hasPosition || initialCameraSet || fitRoute || preview || navActive) return@LaunchedEffect
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        val target = mapTargetGcj02(latitude, longitude) ?: return@LaunchedEffect
        aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(target, MAP_DEFAULT_ZOOM))
        runCatching { aMap.runOnDrawFrame() }
        browseCameraFollower.syncCameraCenter(BrowseMarkerPoint(target.latitude, target.longitude))
        lastBrowseCameraTarget[0] = target
        initialCameraSet = true
    }

    // Unified-zoom expand/collapse camera policy:
    // - Expanding keeps the exact camera pose (0 GL zoom/LOD work, full display-rate GPU reveal).
    // - Collapsing skips camera animation entirely when the user did not pan/zoom/rotate away;
    //   only restores smoothly (with temporary 120 fps boost) when the user moved the map.
    LaunchedEffect(detail) {
        if (!detailTransitionInitialized) {
            detailTransitionInitialized = true
            return@LaunchedEffect
        }
        val view = mapHolder[0] ?: return@LaunchedEffect
        if (detail) {
            // Invalidate home edge snapshot on expand so collapsing back always captures a fresh
            // border with zero stale pre-expand edge ghosting.
            invalidateSnapshot(view)
            return@LaunchedEffect
        }
        if (fitRoute || preview || navActive || !initialCameraSet) {
            return@LaunchedEffect
        }
        val aMap = view.map ?: return@LaunchedEffect
        browseSettleGen.incrementAndGet()
        val target = mapTargetGcj02(latitude, longitude)
        val cur = aMap.cameraPosition
        val needsRestore = cur == null || shouldRestoreHomeCamera(
            currentZoom = cur.zoom,
            currentTilt = cur.tilt,
            currentBearing = cur.bearing,
            currentLat = cur.target?.latitude,
            currentLng = cur.target?.longitude,
            targetLat = target?.latitude,
            targetLng = target?.longitude,
        )
        if (!needsRestore) {
            val action = browseCameraFollower.reattach(
                actualCamera = currentCameraTarget(aMap),
                markerPos = currentBrowseDisplayPoint(),
                nowMs = SystemClock.elapsedRealtime(),
                allowSmooth = !reducedMotionNow,
            )
            handleBrowseCameraAction(aMap, action)
            return@LaunchedEffect
        }
        invalidateSnapshot(view)
        browseCameraFollower.onExternalAnimationStarted(reattachFollow = true)
        lastBrowseCameraTarget[0] = null
        val update = if (target != null) {
            CameraUpdateFactory.newCameraPosition(CameraPosition(target, MAP_DEFAULT_ZOOM, 0f, 0f))
        } else {
            CameraUpdateFactory.zoomTo(MAP_DEFAULT_ZOOM)
        }
        animateCameraSmooth(aMap, update, MAP_CAMERA_RESTORE_MS, stopFirst = true) {
            val action = browseCameraFollower.onExternalAnimationFinished(
                actualCamera = currentCameraTarget(aMap),
                markerPos = currentBrowseDisplayPoint(),
                nowMs = SystemClock.elapsedRealtime(),
                allowSmooth = !reducedMotionNow,
            )
            handleBrowseCameraAction(aMap, action)
        }
    }

    // Refresh home corner edge-blur snapshot once collapse/follow/resume has fully settled.
    LaunchedEffect(homeSettled, firstFrame, paused, browseLoopActive) {
        if (!homeSettled || !firstFrame || paused || browseLoopActive || detailNow || navActiveNow || previewNow) {
            return@LaunchedEffect
        }
        val view = mapHolder[0] ?: return@LaunchedEffect
        if (!snapshotValidNow) {
            scheduleSnapshot(view, HOME_SNAPSHOT_DELAY_MS)
        }
    }

    // Orientation switch changes the home corner crop aspect ratio; refresh edge snapshot cleanly.
    LaunchedEffect(landscape) {
        if (!orientationInitialized) {
            orientationInitialized = true
            return@LaunchedEffect
        }
        val view = mapHolder[0] ?: return@LaunchedEffect
        invalidateSnapshot(view)
        if (firstFrameNow.get() && homeSettledNow && !detailNow && !navActiveNow && !previewNow) {
            scheduleSnapshot(view, HOME_SNAPSHOT_DELAY_MS)
        }
    }

    // Search route preview fit:
    // - Before the initial preview cover reveals, jump straight to the route bounds via
    //   `moveCamera` (zero wasted intermediate zoom-level tile downloads), keep continuous
    //   rendering briefly while GLMapEngine decodes target tiles/labels, and signal
    //   `onPreviewReady` as soon as `onMapScreenShot(..., status == 1)` confirms engine render
    //   completion (or after a bounded timeout so slow/offline networks never hang).
    // - Once revealed (e.g. switching route tabs), keep smooth animated camera adjustments.
    LaunchedEffect(route, fitRoute, preview, previewSessionKey, mapSize, firstFrame) {
        if (!firstFrame || mapSize.width == 0 || mapSize.height == 0) return@LaunchedEffect
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        val pts = route.map { LatLng(it.lat, it.lng) }.filter {
            it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
        }
        if (!fitRoute || pts.size < 2) {
            return@LaunchedEffect
        }
        val bounds = runCatching {
            LatLngBounds.Builder().apply { pts.forEach { include(it) } }.build()
        }.getOrNull() ?: return@LaunchedEffect
        val pad = (32 * context.resources.displayMetrics.density).toInt()
        val update = CameraUpdateFactory.newLatLngBoundsRect(bounds, pad, pad, pad, pad)

        if (preview && revealedPreviewSession[0] != previewSessionKey) {
            delay(PREVIEW_FIT_LAYOUT_SETTLE_MS)
            val settleStartMs = SystemClock.elapsedRealtime()
            var tilesComplete = false
            previewSettling.set(true)
            syncRenderMode(aMap)
            try {
                runCatching {
                    aMap.stopAnimation()
                    aMap.moveCamera(update)
                    aMap.runOnDrawFrame()
                }
                tilesComplete = awaitPreviewTilesReady(aMap)
            } finally {
                previewSettling.set(false)
                syncRenderMode(aMap)
            }
            NavTrace.log(
                "MAP",
                "preview ready complete=$tilesComplete elapsed=${SystemClock.elapsedRealtime() - settleStartMs}ms",
            )
            revealedPreviewSession[0] = previewSessionKey
            currentOnPreviewReady()
            if (!tilesComplete) {
                for (pulseMs in longArrayOf(400L, 600L, 900L)) {
                    delay(pulseMs)
                    runCatching { aMap.runOnDrawFrame() }
                }
            }
            return@LaunchedEffect
        }

        delay(60)
        runCatching {
            animateCameraSmooth(
                aMap = aMap,
                update = update,
                durationMs = 320L,
                stopFirst = true,
            )
        }
        if (preview) {
            delay(380L)
            runCatching { aMap.runOnDrawFrame() }
        }
    }

    // Explicit navigation camera transitions: Overview ("总览"), Return-to-Follow ("跟随"),
    // Manual/Auto Recenter ("回正"), and camera height preference changes.
    // Deliberately NOT keyed on `navCarPose` so 1 Hz GPS ticks never fight Overview panning or
    // cancel an in-flight zoom/tilt transition mid-way.
    LaunchedEffect(navActive, navFullView, navCameraHeight, navDrivingTiltDeg, navRecenterKey, autoNavRecenterTick, mapSize) {
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        if (!navActive) {
            navCameraTransitioning.set(false)
            drivingInterpolating.set(false)
            drivingLoopActive = false
            navVisualPose[0] = null
            navInterpFrom[0] = null
            navInterpTo[0] = null
            lastNavPoseTickMs[0] = 0L
            setNavDetached(false)
            syncRenderMode(aMap)
            lastAppliedNavActive[0] = false
            lastAppliedNavFullView[0] = false
            lastHandledNavRecenterKey[0] = navRecenterKey
            lastHandledAutoRecenterTick[0] = autoNavRecenterTick
            return@LaunchedEffect
        }

        val enteringNav = !lastAppliedNavActive[0]
        val fullViewChanged = lastAppliedNavFullView[0] != navFullView
        val camHeightChanged = lastAppliedNavCamHeight[0] != navCameraHeight
        val tiltChanged = abs(lastAppliedNavTilt[0] - navDrivingTiltDeg) > 0.1f
        val explicitRecenter = shouldConsumeNavRecenterTrigger(navRecenterKey, lastHandledNavRecenterKey[0])
        if (explicitRecenter) lastHandledNavRecenterKey[0] = navRecenterKey
        val autoRecenter = shouldConsumeNavRecenterTrigger(autoNavRecenterTick, lastHandledAutoRecenterTick[0])
        if (autoRecenter) lastHandledAutoRecenterTick[0] = autoNavRecenterTick

        lastAppliedNavActive[0] = true
        lastAppliedNavFullView[0] = navFullView
        lastAppliedNavCamHeight[0] = navCameraHeight
        lastAppliedNavTilt[0] = navDrivingTiltDeg

        if (navFullView) {
            dragGen[0]++
            setNavDetached(false)
            navCameraTransitioning.set(true)
            try {
                val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
                val padX = (36 * density).toInt()
                val padTop = (160 * density).toInt()
                val padBottom = (120 * density).toInt()
                val overviewPose = AmapNavRouteVisuals.computeOverviewCameraTarget(
                    route = latestRoute,
                    viewportWidthPx = mapSize.width,
                    viewportHeightPx = mapSize.height,
                    density = density,
                    padLeftPx = padX,
                    padRightPx = padX,
                    padTopPx = padTop,
                    padBottomPx = padBottom,
                )
                if (overviewPose != null) {
                    glideCameraTo(
                        aMap = aMap,
                        endPoseProvider = { overviewPose },
                        durationMs = NAV_OVERVIEW_GLIDE_MS,
                        entering3d = false,
                        shouldContinue = { navActiveNow && fullViewNow && !touchActive.get() },
                    )
                }
            } finally {
                navCameraTransitioning.set(false)
            }
            // Gently drain newly downloaded wide-area tiles so Overview finishes crisply.
            for (pulseMs in longArrayOf(160L, 380L, 720L, 1_200L)) {
                delay(pulseMs)
                if (!navActiveNow || !fullViewNow) break
                runCatching { aMap.runOnDrawFrame() }
            }
            return@LaunchedEffect
        }

        // Ignore pure viewport size jitters while user is manually browsing away in driving mode.
        val shouldTransitionToCar = enteringNav || fullViewChanged || camHeightChanged || tiltChanged || explicitRecenter || autoRecenter
        if (!shouldTransitionToCar && navDetachedFlag[0]) return@LaunchedEffect

        dragGen[0]++
        setNavDetached(false)
        navCameraTransitioning.set(true)
        try {
            val visualPose = navVisualPose[0]
            val pose = latestNavCarPose
            val carLatLng = when {
                visualPose != null -> LatLng(visualPose.lat, visualPose.lng)
                pose.valid -> LatLng(pose.lat, pose.lng)
                else -> mapTargetGcj02(latestLat, latestLng)
                    ?: latestRoute.firstOrNull()?.let { LatLng(it.lat, it.lng) }
            }
            if (carLatLng != null) {
                val routeStartBearing = AmapNavRouteVisuals.computeRouteBearingAt(latestRoute, 0f)
                val bearing = when {
                    visualPose != null -> visualPose.bearing
                    pose.valid && pose.bearing.isFinite() -> AmapNavRouteVisuals.normalizeBearing(pose.bearing)
                    routeStartBearing != null -> routeStartBearing
                    else -> 0f
                }
                val fallbackEndPose = resolveDrivingCameraPose(
                    carLat = carLatLng.latitude,
                    carLng = carLatLng.longitude,
                    bearingDeg = bearing,
                )
                val durationMs = when {
                    fullViewChanged -> NAV_OVERVIEW_GLIDE_MS
                    enteringNav -> NAV_RECENTER_GLIDE_MS
                    else -> NAV_RECENTER_GLIDE_MS
                }
                glideCameraTo(
                    aMap = aMap,
                    endPoseProvider = {
                        val liveVisual = navVisualPose[0]
                        if (liveVisual != null) {
                            resolveDrivingCameraPose(
                                carLat = liveVisual.lat,
                                carLng = liveVisual.lng,
                                bearingDeg = liveVisual.bearing,
                            )
                        } else {
                            fallbackEndPose
                        }
                    },
                    durationMs = durationMs,
                    entering3d = true,
                    shouldContinue = { navActiveNow && !fullViewNow && !navDetachedFlag[0] && !touchActive.get() },
                )
            }
        } finally {
            navCameraTransitioning.set(false)
        }
        currentOnFinishExitFullView()
    }

    // Retarget continuous VSync interpolation whenever a new 1 Hz road-matched car pose arrives.
    // Replaces the legacy 0 ms marker jump + 320 ms ease-in-out animateCamera chase that caused
    // 1 Hz stop-and-go camera stutter and marker jitter in both real GPS and emulator navigation.
    LaunchedEffect(navActive, navCarPose) {
        val aMap = mapHolder[0]?.map
        if (!navActive) {
            drivingInterpolating.set(false)
            drivingLoopActive = false
            navVisualPose[0] = null
            navInterpFrom[0] = null
            navInterpTo[0] = null
            lastNavPoseTickMs[0] = 0L
            syncRenderMode(aMap)
            return@LaunchedEffect
        }
        if (!navCarPose.valid) return@LaunchedEffect
        val targetPose = AmapNavRouteVisuals.DrivingPoseSample(
            lat = navCarPose.lat,
            lng = navCarPose.lng,
            bearing = AmapNavRouteVisuals.normalizeBearing(navCarPose.bearing),
        )
        val nowMs = SystemClock.elapsedRealtime()
        val prevTickMs = lastNavPoseTickMs[0]
        val intervalMs = if (prevTickMs > 0L) nowMs - prevTickMs else 0L
        lastNavPoseTickMs[0] = nowMs

        val curVisual = navVisualPose[0]
        val overlayPassed = latestNavMapOverlay.passedVertexIndex
        val distM = if (curVisual != null) {
            BaiduMappers.haversine(curVisual.lat, curVisual.lng, targetPose.lat, targetPose.lng)
        } else {
            Double.NaN
        }
        val bearingDelta = if (curVisual != null) {
            abs(AmapNavRouteVisuals.shortestBearingDelta(curVisual.bearing, targetPose.bearing))
        } else {
            Float.NaN
        }
        val durationMs = if (curVisual == null || reducedMotionNow) {
            0L
        } else {
            AmapNavRouteVisuals.resolveDrivingInterpDurationMs(intervalMs, distM)
        }

        if (curVisual != null && distM.isFinite() && distM < 0.05 && bearingDelta.isFinite() && bearingDelta < 0.25f) {
            navVisualPose[0] = targetPose
            navInterpFrom[0] = targetPose
            navInterpTo[0] = targetPose
            drivingInterpolating.set(false)
            drivingLoopActive = false
            syncRenderMode(aMap)
            return@LaunchedEffect
        }

        if (durationMs <= 0L) {
            navVisualPose[0] = targetPose
            navInterpFrom[0] = targetPose
            navInterpTo[0] = targetPose
            navPassedFrom[0] = overlayPassed
            navPassedTo[0] = overlayPassed
            drivingInterpolating.set(false)
            drivingLoopActive = false
            if (aMap != null && !fullViewNow && !navDetachedFlag[0] && !navCameraTransitioning.get() && !touchActive.get()) {
                val endPose = resolveDrivingCameraPose(targetPose.lat, targetPose.lng, targetPose.bearing)
                runCatching {
                    aMap.stopAnimation()
                    aMap.moveCamera(
                        CameraUpdateFactory.newCameraPosition(
                            CameraPosition(
                                LatLng(endPose.lat, endPose.lng),
                                endPose.zoom,
                                endPose.tilt,
                                endPose.bearing,
                            ),
                        ),
                    )
                }
                lastCameraBearing[0] = endPose.bearing
                applyNavMarkers(targetPose, endPose.bearing)
            } else {
                applyNavMarkers(targetPose, lastCameraBearing[0])
            }
            routeHolder[0]?.let { poly ->
                val count = lastRoutePointsCount[0]
                if (count >= 2) {
                    val maxIdx = (count - 1).toFloat()
                    val clamped = overlayPassed.coerceIn(0f, maxIdx)
                    runCatching { poly.setShownRange(clamped, maxIdx) }
                    lastPassedApplied[0] = clamped
                }
            }
            syncRenderMode(aMap)
            return@LaunchedEffect
        }

        navInterpFrom[0] = curVisual
        navInterpTo[0] = targetPose
        navPassedFrom[0] = if (lastPassedApplied[0] >= 0f) lastPassedApplied[0] else overlayPassed
        navPassedTo[0] = overlayPassed
        navInterpStartNs[0] = System.nanoTime()
        navInterpDurationNs[0] = durationMs * 1_000_000L
        if (drivingInterpolating.compareAndSet(false, true)) {
            syncRenderMode(aMap)
        }
        if (!drivingLoopActive) {
            drivingLoopActive = true
        }
    }

    // VSync-locked driving frame loop: advances car puck, compass ring, passed-route erasing, and
    // 3D follow camera in the exact same display frame so camera and car never drift or jitter.
    LaunchedEffect(navActive, paused, drivingLoopActive) {
        if (!navActive || paused || !drivingLoopActive) return@LaunchedEffect
        val aMap = mapHolder[0]?.map ?: run {
            drivingInterpolating.set(false)
            drivingLoopActive = false
            return@LaunchedEffect
        }
        try {
            while (currentCoroutineContext().isActive && navActiveNow && !pausedNow && drivingLoopActive) {
                val frameNs = withFrameNanos { it }
                val from = navInterpFrom[0]
                val to = navInterpTo[0]
                val durationNs = navInterpDurationNs[0]
                if (from == null || to == null || durationNs <= 0L) {
                    drivingInterpolating.set(false)
                    drivingLoopActive = false
                    syncRenderMode(aMap)
                    break
                }
                val elapsedNs = (frameNs - navInterpStartNs[0]).coerceAtLeast(0L)
                val fraction = (elapsedNs.toDouble() / durationNs.toDouble()).toFloat().coerceIn(0f, 1f)
                val framePose = AmapNavRouteVisuals.interpolateDrivingPose(from, to, fraction)
                navVisualPose[0] = framePose

                val poly = routeHolder[0]
                val count = lastRoutePointsCount[0]
                if (poly != null && count >= 2) {
                    val maxIdx = (count - 1).toFloat()
                    val fromP = navPassedFrom[0]
                    val toP = navPassedTo[0]
                    if (fromP >= 0f && toP >= 0f) {
                        val passedNow = (fromP + (toP - fromP) * fraction).coerceIn(0f, maxIdx)
                        if (abs(passedNow - lastPassedApplied[0]) >= 0.005f) {
                            runCatching { poly.setShownRange(passedNow, maxIdx) }
                            lastPassedApplied[0] = passedNow
                        }
                    }
                }

                if (!fullViewNow && !navDetachedFlag[0] && !navCameraTransitioning.get() && !touchActive.get()) {
                    val camPose = resolveDrivingCameraPose(
                        carLat = framePose.lat,
                        carLng = framePose.lng,
                        bearingDeg = framePose.bearing,
                    )
                    runCatching {
                        aMap.moveCamera(
                            CameraUpdateFactory.newCameraPosition(
                                CameraPosition(
                                    LatLng(camPose.lat, camPose.lng),
                                    camPose.zoom,
                                    camPose.tilt,
                                    camPose.bearing,
                                ),
                            ),
                        )
                    }
                    lastCameraBearing[0] = camPose.bearing
                    applyNavMarkers(framePose, camPose.bearing)
                } else {
                    applyNavMarkers(framePose, lastCameraBearing[0])
                }

                if (fraction >= 1f) {
                    drivingInterpolating.set(false)
                    drivingLoopActive = false
                    syncRenderMode(aMap)
                    break
                }
            }
        } finally {
            if (!navActiveNow || pausedNow || !drivingLoopActive) {
                drivingInterpolating.set(false)
                syncRenderMode(aMap)
            }
        }
    }

    // Display-only browse/cruise blue-dot smoother (CE-019) + lockstep camera follower (CE-025):
    // glides marker and background map together in the same VSync frame without feeding any
    // interpolated coordinates back into real data judgments (speed/limit/camera/interval/route).
    LaunchedEffect(
        navActive,
        preview,
        fitRoute,
        paused,
        hasPosition,
        follow,
        isMoving,
        accuracyM,
        latitude,
        longitude,
        reducedMotionNow,
    ) {
        val aMap = mapHolder[0]?.map
        if (navActive || preview || fitRoute || paused || !hasPosition) {
            browseSmoother.reset()
            if (navActive || preview || fitRoute) {
                browseCameraFollower.reset()
            } else {
                browseCameraFollower.onPaused()
            }
            lastSubmittedBrowseTarget[0] = null
            lastBrowseCameraTarget[0] = null
            browseMarkerInterpolating.set(false)
            browseLoopActive = false
            syncRenderMode(aMap)
            return@LaunchedEffect
        }
        val target = mapTargetGcj02(latitude, longitude) ?: run {
            browseSmoother.reset()
            browseCameraFollower.onPaused()
            lastSubmittedBrowseTarget[0] = null
            lastBrowseCameraTarget[0] = null
            browseMarkerInterpolating.set(false)
            browseLoopActive = false
            syncRenderMode(aMap)
            return@LaunchedEffect
        }
        val nowMs = SystemClock.elapsedRealtime()
        val rawPt = BrowseMarkerPoint(target.latitude, target.longitude)
        val allowSmooth = !reducedMotionNow
        val coordChanged = lastSubmittedBrowseTarget[0] != rawPt || browseSmoother.current == null
        val shouldAnimateMarker = if (coordChanged || !allowSmooth) {
            lastSubmittedBrowseTarget[0] = rawPt
            browseSmoother.submit(
                lat = rawPt.lat,
                lng = rawPt.lng,
                nowMs = nowMs,
                allowSmooth = allowSmooth,
            )
        } else {
            browseSmoother.isAnimating
        }
        val markerPt = if (shouldAnimateMarker) {
            browseSmoother.sampleAt(nowMs) ?: rawPt
        } else {
            markerHolder[0]?.let { marker ->
                if (!navActiveNow && lastMarkerTarget[0] != target) {
                    marker.position = target
                    lastMarkerTarget[0] = target
                    runCatching { aMap?.runOnDrawFrame() }
                }
            }
            rawPt
        }

        val cameraAction = browseCameraFollower.onSample(
            rawTarget = rawPt,
            markerPos = markerPt,
            actualCamera = currentCameraTarget(aMap),
            follow = follow,
            isMoving = isMoving,
            accuracyM = accuracyM,
            nowMs = nowMs,
            allowSmooth = allowSmooth,
        )
        handleBrowseCameraAction(aMap, cameraAction)
    }

    // Single shared VSync frame loop for the display-only browse blue dot (CE-019) and lockstep
    // browse camera follow/convergence (CE-025). Stops immediately once both settle and returns
    // to RENDERMODE_WHEN_DIRTY + runOnDrawFrame() while restoring home MapEdgeBlur cleanly.
    LaunchedEffect(navActive, preview, fitRoute, paused, browseLoopActive) {
        if (navActive || preview || fitRoute || paused || !browseLoopActive) return@LaunchedEffect
        val aMap = mapHolder[0]?.map ?: run {
            browseMarkerInterpolating.set(false)
            browseLoopActive = false
            return@LaunchedEffect
        }
        try {
            while (currentCoroutineContext().isActive && !navActiveNow && !previewNow && !pausedNow && browseLoopActive) {
                withFrameNanos { }
                val nowMs = SystemClock.elapsedRealtime()
                val pt = browseSmoother.sampleAt(nowMs) ?: currentBrowseDisplayPoint()
                if (pt != null) {
                    val pos = LatLng(pt.lat, pt.lng)
                    markerHolder[0]?.let { marker ->
                        if (lastMarkerTarget[0] != pos) {
                            marker.position = pos
                            lastMarkerTarget[0] = pos
                        }
                    }
                    val camPt = browseCameraFollower.sampleAt(nowMs, pt)
                    if (camPt != null) {
                        applyBrowseCameraCenter(aMap, camPt, kickDrawFrame = false)
                    }
                }
                if (!browseSmoother.isAnimating && !browseCameraFollower.isConverging) {
                    browseMarkerInterpolating.set(false)
                    browseLoopActive = false
                    syncRenderMode(aMap)
                    mapHolder[0]?.let { view ->
                        if (!snapshotValidNow) {
                            scheduleSnapshot(view, HOME_SNAPSHOT_DELAY_MS)
                        }
                    }
                    break
                }
            }
        } finally {
            if (navActiveNow || previewNow || pausedNow || !browseLoopActive) {
                browseMarkerInterpolating.set(false)
                syncRenderMode(aMap)
            }
        }
    }

    // Live traffic layer: never toggle mid-expand/collapse spring to avoid Frame-0 GL stalls.
    LaunchedEffect(trafficEnabled, interactive, homeSettled, navActive, preview, firstFrame) {
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        val showTraffic = resolveDesiredTraffic(
            trafficEnabled = trafficEnabled,
            interactive = interactive,
            homeSettled = homeSettled,
            navActive = navActive,
            preview = preview,
            lastApplied = lastTrafficApplied[0],
        )
        if (lastTrafficApplied[0] == showTraffic) return@LaunchedEffect
        if (runCatching { aMap.isTrafficEnabled = showTraffic }.isSuccess) {
            lastTrafficApplied[0] = showTraffic
        }
    }

    // Show soft 3D extruded buildings in tilted 3D driving view; keep home/browse flat for 120 FPS.
    LaunchedEffect(navActive, navFullView, firstFrame) {
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        val show3dBuildings = navActive && !navFullView
        if (lastBuildingsApplied[0] == show3dBuildings) return@LaunchedEffect
        if (runCatching { aMap.showBuildings(show3dBuildings) }.isSuccess) {
            lastBuildingsApplied[0] = show3dBuildings
        }
    }

    // User-initiated browse recenter: reattaches follow and yields during explicit animation.
    LaunchedEffect(recenterKey) {
        if (recenterKey == 0 || navActiveNow || previewNow) return@LaunchedEffect
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        val target = mapTargetGcj02(latitude, longitude) ?: return@LaunchedEffect
        browseSettleGen.incrementAndGet()
        browseCameraFollower.onExternalAnimationStarted(reattachFollow = true)
        lastBrowseCameraTarget[0] = null
        val update = if (recenterZoomReset) {
            CameraUpdateFactory.newCameraPosition(CameraPosition(target, MAP_DEFAULT_ZOOM, 0f, 0f))
        } else {
            CameraUpdateFactory.newLatLng(target)
        }
        animateCameraSmooth(aMap, update, MAP_RECENTER_ANIM_MS, stopFirst = true) {
            val action = browseCameraFollower.onExternalAnimationFinished(
                actualCamera = currentCameraTarget(aMap),
                markerPos = currentBrowseDisplayPoint(),
                nowMs = SystemClock.elapsedRealtime(),
                allowSmooth = !reducedMotionNow,
            )
            handleBrowseCameraAction(aMap, action)
        }
    }

    // Sync day/night, browse/navi, and user-selected base-map style (offline custom or built-in).
    // Cross-mode custom transitions (e.g. velora_light [NORMAL] <-> velora_light_navi [NAVI])
    // run in two phases so AMap's GL engine finishes the native mode switch before applying the
    // custom style overlay.
    LaunchedEffect(darkMap, navActive, mapStyle, firstFrame, paused) {
        if (paused) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val aMap = view.map ?: return@LaunchedEffect
        val desired = AmapMapStyle.resolve(mapStyle, darkMap = darkMap, navActive = navActive)
        val previous = lastAppliedStyle[0]
        if (previous?.signature == desired.signature) return@LaunchedEffect

        val appliedSig = when {
            AmapMapStyle.needsTwoPhaseStyleSwitch(previous, desired) -> {
                val frozenFrame = captureCurrentMapFrame(view)
                currentOnStyleCoverChange(true, frozenFrame)
                styleSwitching.set(true)
                syncRenderMode(aMap)
                try {
                    // Wait for Compose to commit & present the frozen cover frame BEFORE Phase 1
                    // switches AMap's engine to built-in MAP_TYPE_NORMAL.
                    withFrameNanos { }
                    withFrameNanos { }
                    if (AmapMapStyle.prepareModeSwitch(aMap, desired)) {
                        lastAppliedStyle[0] = AmapMapStyle.ResolvedStyle(
                            mapType = desired.customMapType,
                            customAssetDir = null,
                            customMapType = desired.customMapType,
                            signature = "mode:${desired.customMapType}",
                        )
                    } else {
                        lastAppliedStyle[0] = null
                    }
                    delay(STYLE_MODE_SWITCH_SETTLE_MS)
                    val sig = AmapMapStyle.applyCustomStyleOnly(context, aMap, desired)
                    delay(STYLE_CUSTOM_PAINT_SETTLE_MS)
                    NavTrace.log(
                        "AMAP_STYLE",
                        "twoPhase ${previous?.signature} -> ${desired.signature} ok=${sig != null} frame=${frozenFrame != null}",
                    )
                    sig
                } finally {
                    styleSwitching.set(false)
                    syncRenderMode(aMap)
                    currentOnStyleCoverChange(false, null)
                }
            }
            previous != null &&
                previous.customAssetDir != null &&
                desired.customAssetDir != null &&
                previous.customMapType == desired.customMapType -> {
                AmapMapStyle.applyCustomStyleOnly(context, aMap, desired)
            }
            else -> {
                AmapMapStyle.apply(context, aMap, mapStyle, darkMap = darkMap, navActive = navActive)
            }
        }
        if (appliedSig != null) {
            lastAppliedStyle[0] = desired
        }
        invalidateSnapshot(view)
        if (firstFrame && homeSettledNow && !detailNow && !navActiveNow && !previewNow) {
            scheduleSnapshot(view, 220)
        }
    }

    // Restore flat 2D browse camera cleanly when navigation ends.
    LaunchedEffect(resetKey) {
        if (resetKey == 0 || navActiveNow) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val aMap = view.map ?: return@LaunchedEffect
        browseSettleGen.incrementAndGet()
        lastBrowseCameraTarget[0] = null
        navCameraTransitioning.set(false)
        setNavDetached(false)
        runCatching {
            val showTraffic = trafficEnabledNow && detailNow && !previewNow
            aMap.isTrafficEnabled = showTraffic
            lastTrafficApplied[0] = showTraffic
        }
        val target = mapTargetGcj02(latitude, longitude) ?: runCatching { aMap.cameraPosition?.target }.getOrNull()
        if (target != null) {
            browseCameraFollower.onExternalAnimationStarted(reattachFollow = true)
            val flatPose = AmapNavRouteVisuals.CameraPose(
                lat = target.latitude,
                lng = target.longitude,
                zoom = MAP_DEFAULT_ZOOM,
                tilt = 0f,
                bearing = 0f,
            )
            try {
                glideCameraTo(
                    aMap = aMap,
                    endPoseProvider = { flatPose },
                    durationMs = 380,
                    entering3d = false,
                    shouldContinue = { !navActiveNow && !touchActive.get() },
                )
            } finally {
                val action = browseCameraFollower.onExternalAnimationFinished(
                    actualCamera = currentCameraTarget(aMap),
                    markerPos = currentBrowseDisplayPoint(),
                    nowMs = SystemClock.elapsedRealtime(),
                    allowSmooth = !reducedMotionNow,
                )
                handleBrowseCameraAction(aMap, action)
            }
        } else {
            val action = browseCameraFollower.reattach(
                actualCamera = currentCameraTarget(aMap),
                markerPos = currentBrowseDisplayPoint(),
                nowMs = SystemClock.elapsedRealtime(),
                allowSmooth = !reducedMotionNow,
            )
            handleBrowseCameraAction(aMap, action)
        }
    }

    AndroidView(
        modifier = modifier
            .graphicsLayer { alpha = mapAlpha }
            .onSizeChanged { mapSize = it },
        onRelease = {
            createdView[0]?.let { destroyMapOnce(it) }
            createdView[0] = null
            mapHolder[0] = null
        },
        factory = { ctx ->
            val container = FrameLayout(ctx)
            val initialTarget = mapTargetGcj02(latitude, longitude)
            val view = if (initialTarget != null) {
                val initZoom = if (previewNow) PREVIEW_IDLE_ZOOM else MAP_DEFAULT_ZOOM
                val options = AMapOptions().camera(CameraPosition(initialTarget, initZoom, 0f, 0f))
                TextureMapView(ctx, options)
            } else {
                TextureMapView(ctx)
            }
            createdView[0] = view
            mapHolder[0] = view
            container.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            view.onCreate(null)
            if (!pausedNow && mapResumed.compareAndSet(false, true)) {
                view.onResume()
            }
            view.map?.apply {
                val initialStyle = AmapMapStyle.resolve(mapStyleNow, darkMap = darkMapNow, navActive = navActiveNow)
                if (AmapMapStyle.apply(context, this, mapStyleNow, darkMap = darkMapNow, navActive = navActiveNow) != null) {
                    lastAppliedStyle[0] = initialStyle
                }
                val initialTraffic = trafficEnabledNow && interactive && !previewNow
                isTrafficEnabled = initialTraffic
                lastTrafficApplied[0] = initialTraffic
                showBuildings(false)
                showIndoorMap(false)
                uiSettings.apply {
                    isZoomControlsEnabled = false
                    isScaleControlsEnabled = false
                    isCompassEnabled = false
                    isMyLocationButtonEnabled = false
                    isTiltGesturesEnabled = false
                    logoPosition = AMapOptions.LOGO_POSITION_BOTTOM_CENTER
                }
                setInteractive(uiSettings, interactive)
                if (initialTarget != null && !previewNow) {
                    browseCameraFollower.syncCameraCenter(
                        BrowseMarkerPoint(initialTarget.latitude, initialTarget.longitude),
                    )
                    lastBrowseCameraTarget[0] = initialTarget
                    initialCameraSet = true
                }
                setOnMapLoadedListener {
                    if (firstFrameSeen.compareAndSet(false, true)) {
                        firstFrameNow.set(true)
                        firstFrame = true
                        scheduleSnapshot(view, HOME_SNAPSHOT_DELAY_MS)
                    }
                    runCatching { runOnDrawFrame() }
                    NavTrace.log("AMAP_VIEW", "loaded id=${System.identityHashCode(view)}")
                }
                setOnCameraChangeListener(object : AMap.OnCameraChangeListener {
                    override fun onCameraChange(position: CameraPosition?) {
                        if (position != null) {
                            lastCameraBearing[0] = position.bearing
                            if (navActiveNow && (touchActive.get() || navDetachedFlag[0] || fullViewNow || !drivingInterpolating.get())) {
                                syncNavMarkerAngles(position.bearing)
                            }
                        }
                        // Invalidate once on motion start instead of spamming main-thread
                        // snapshot cancellations on every frame of a camera animation.
                        if (cameraMoving.compareAndSet(false, true)) {
                            if (snapshotValidNow || pendingSnapshot[0] != null) {
                                invalidateSnapshot(view)
                            }
                            syncRenderMode(this@apply)
                        }
                    }

                    override fun onCameraChangeFinish(position: CameraPosition?) {
                        if (position != null) {
                            lastCameraBearing[0] = position.bearing
                            if (navActiveNow && !drivingInterpolating.get()) {
                                syncNavMarkerAngles(position.bearing)
                            }
                        }
                        cameraMoving.set(false)
                        syncRenderMode(this@apply)
                        if (!navActiveNow && !previewNow && !touchActive.get() && browseCameraFollower.isWaitingForGestureSettle) {
                            browseSettleGen.incrementAndGet()
                            val settleAction = browseCameraFollower.onUserGestureSettled(
                                actualCamera = position?.target?.let { BrowseMarkerPoint(it.latitude, it.longitude) }
                                    ?: currentCameraTarget(this@apply),
                                markerPos = currentBrowseDisplayPoint(),
                                nowMs = SystemClock.elapsedRealtime(),
                                allowSmooth = !reducedMotionNow,
                            )
                            handleBrowseCameraAction(this@apply, settleAction)
                        }
                        if (shouldScheduleHomeEdgeSnapshot(
                                active = active[0],
                                detail = detailNow,
                                homeSettled = homeSettledNow,
                                navActive = navActiveNow,
                                preview = previewNow,
                                paused = pausedNow,
                                cameraMoving = false,
                                cameraAnimating = cameraAnimating.get(),
                                browseCameraFollowing = browseMarkerInterpolating.get() && browseCameraFollower.canDriveCamera,
                                firstFrame = firstFrameNow.get(),
                                hasPositionOrRevealed = hasPositionNow.get() || revealStarted,
                            )
                        ) {
                            scheduleSnapshot(view, HOME_SNAPSHOT_DELAY_MS)
                        }
                    }
                })
                setOnMapTouchListener { ev ->
                    if (interactiveNow || navActiveNow) {
                        when (ev.actionMasked) {
                            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE -> {
                                touchIdleGen.incrementAndGet()
                                if (touchActive.compareAndSet(false, true)) {
                                    syncRenderMode(this)
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                touchActive.set(false)
                                val idleGen = touchIdleGen.incrementAndGet()
                                mainHandler.postDelayed({
                                    if (idleGen == touchIdleGen.get()) {
                                        syncRenderMode(this)
                                    }
                                }, TOUCH_BOOST_IDLE_MS)
                            }
                        }
                    }
                    // Expanded browse map gesture arbitration (CE-025): single-finger pan detaches
                    // auto-follow; two-finger pinch/rotate pauses and preserves zoom & rotation.
                    if (interactiveNow && !navActiveNow && !previewNow) {
                        when (ev.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                browseSettleGen.incrementAndGet()
                                browseTouchDownX[0] = ev.x
                                browseTouchDownY[0] = ev.y
                                browseTouchMultiPointer[0] = false
                                browseTouchPanned[0] = false
                                lastBrowseCameraTarget[0] = null
                                browseCameraFollower.onUserTouchDown()
                            }
                            MotionEvent.ACTION_POINTER_DOWN -> {
                                browseTouchMultiPointer[0] = true
                                lastBrowseCameraTarget[0] = null
                                browseCameraFollower.onUserTouchDown()
                            }
                            MotionEvent.ACTION_MOVE -> {
                                if (ev.pointerCount >= 2) {
                                    browseTouchMultiPointer[0] = true
                                } else if (!browseTouchMultiPointer[0] && !browseTouchPanned[0]) {
                                    val dx = ev.x - browseTouchDownX[0]
                                    val dy = ev.y - browseTouchDownY[0]
                                    if (dx * dx + dy * dy >= browseTouchSlopPx * browseTouchSlopPx) {
                                        browseTouchPanned[0] = true
                                        browseCameraFollower.onUserPanDetected()
                                    }
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                val wasMulti = browseTouchMultiPointer[0]
                                val wasPan = browseTouchPanned[0]
                                browseTouchMultiPointer[0] = false
                                browseTouchPanned[0] = false
                                val waitForSettle = !wasPan && (wasMulti || cameraMoving.get())
                                val action = browseCameraFollower.onUserTouchUp(
                                    waitForSettle = waitForSettle,
                                    actualCamera = currentCameraTarget(this),
                                    markerPos = currentBrowseDisplayPoint(),
                                    nowMs = SystemClock.elapsedRealtime(),
                                    allowSmooth = !reducedMotionNow,
                                )
                                handleBrowseCameraAction(this, action)
                                if (waitForSettle) {
                                    val settleGen = browseSettleGen.incrementAndGet()
                                    mainHandler.postDelayed({
                                        if (active[0] && settleGen == browseSettleGen.get() && !navActiveNow && !previewNow) {
                                            val settleAction = browseCameraFollower.onUserGestureSettled(
                                                actualCamera = currentCameraTarget(this),
                                                markerPos = currentBrowseDisplayPoint(),
                                                nowMs = SystemClock.elapsedRealtime(),
                                                allowSmooth = !reducedMotionNow,
                                            )
                                            handleBrowseCameraAction(this, settleAction)
                                        }
                                    }, BROWSE_GESTURE_SETTLE_FALLBACK_MS)
                                }
                            }
                        }
                    }
                    if (!navActiveNow || fullViewNow) return@setOnMapTouchListener
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN -> {
                            navCameraTransitioning.set(false)
                            dragGen[0]++
                            currentOnNavUserGesture()
                            setNavDetached(true)
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            if (navDetachedFlag[0]) {
                                val gen = ++dragGen[0]
                                mainHandler.postDelayed({
                                    if (gen == dragGen[0] && navActiveNow && !fullViewNow) {
                                        autoNavRecenterTick += 1
                                    }
                                }, NAV_DRAG_RECENTER_MS)
                            }
                        }
                    }
                }
            }
            container
        },
        update = {
            val view = mapHolder[0] ?: return@AndroidView
            val aMap = view.map ?: return@AndroidView
            if (lastInteractiveApplied[0] != interactive) {
                lastInteractiveApplied[0] = interactive
                setInteractive(aMap.uiSettings, interactive)
                if (!interactive) {
                    touchActive.set(false)
                }
                syncRenderMode(aMap)
            }
            hasPositionNow.set(hasPosition)

            // Route polyline (traffic-colored textured ribbon + passed-route erasing) & end marker.
            val effectiveRoute = if (navMapOverlay.routePoints.size >= 2) navMapOverlay.routePoints else route
            val routeWidthNow = if (navActive && !navFullView) navRouteWidth else previewRouteWidth
            val routeStyleKey = buildString {
                append(navMapOverlay.routeRevision)
                append(':')
                append(effectiveRoute.size)
                append(':')
                append(System.identityHashCode(effectiveRoute))
                append(':')
                append(navActive)
                append(':')
                append(navFullView)
                append(':')
                append(darkMap)
            }
            val poly = routeHolder[0]
            val endMarker = endMarkerHolder[0]
            if (lastRouteStyleKey[0] != routeStyleKey || ((poly == null || endMarker == null) && effectiveRoute.size >= 2)) {
                lastRouteStyleKey[0] = routeStyleKey
                val routePts = ArrayList<LatLng>(effectiveRoute.size)
                val texIndices = ArrayList<Int>(effectiveRoute.size)
                val overlayTraffic = navMapOverlay.trafficIndices
                val alignTraffic = navMapOverlay.routePoints.size == effectiveRoute.size &&
                    overlayTraffic.size == effectiveRoute.size
                effectiveRoute.forEachIndexed { idx, pt ->
                    if (pt.lat.isFinite() && pt.lng.isFinite() &&
                        pt.lat in -90.0..90.0 && pt.lng in -180.0..180.0
                    ) {
                        routePts += LatLng(pt.lat, pt.lng)
                        val statusIdx = if (alignTraffic) {
                            overlayTraffic[idx].coerceIn(0, navRouteTextures.lastIndex)
                        } else {
                            AmapNavRouteVisuals.TRAFFIC_UNKNOWN
                        }
                        texIndices += statusIdx
                    }
                }
                if (routePts.size >= 2) {
                    poly?.remove()
                    val maxIdx = (routePts.size - 1).toFloat()
                    val passed = if (navActive) {
                        navMapOverlay.passedVertexIndex.coerceIn(0f, maxIdx)
                    } else {
                        0f
                    }
                    val opts = PolylineOptions()
                        .addAll(routePts)
                        .width(routeWidthNow)
                        .setUseTexture(true)
                        .setCustomTextureList(navRouteTextures)
                        .setCustomTextureIndex(texIndices)
                        .lineCapType(PolylineOptions.LineCapType.LineCapRound)
                        .lineJoinType(PolylineOptions.LineJoinType.LineJoinRound)
                        .zIndex(5f)
                    if (navActive) {
                        opts.setEraseTexture(true, navPassedRouteTexture)
                        opts.setShownRange(passed, maxIdx)
                    }
                    routeHolder[0] = aMap.addPolyline(opts)
                    lastRoutePointsCount[0] = routePts.size
                    lastPassedApplied[0] = passed
                    navPassedFrom[0] = passed
                    navPassedTo[0] = passed
                    val endPt = routePts.last()
                    if (endMarker == null) {
                        endMarkerHolder[0] = aMap.addMarker(
                            MarkerOptions()
                                .position(endPt)
                                .icon(endMarkerIcon)
                                .anchor(0.5f, 0.5f)
                                .zIndex(11f)
                                .setFlat(true),
                        )
                    } else {
                        endMarker.position = endPt
                    }
                } else {
                    poly?.remove()
                    routeHolder[0] = null
                    lastRoutePointsCount[0] = 0
                    lastPassedApplied[0] = -1f
                    navPassedFrom[0] = -1f
                    navPassedTo[0] = -1f
                    endMarker?.remove()
                    endMarkerHolder[0] = null
                }
            } else if (navActive && !drivingInterpolating.get() && poly != null && lastRoutePointsCount[0] >= 2) {
                val maxIdx = (lastRoutePointsCount[0] - 1).toFloat()
                val passed = navMapOverlay.passedVertexIndex.coerceIn(0f, maxIdx)
                if (abs(passed - lastPassedApplied[0]) >= 0.02f) {
                    runCatching { poly.setShownRange(passed, maxIdx) }
                    lastPassedApplied[0] = passed
                }
            }

            // 3D intersection turn arrow (NavigateArrow) bending across the upcoming maneuver.
            val desiredArrowPts = if (navActive && !navFullView) {
                navMapOverlay.turnArrowPoints
            } else {
                emptyList()
            }
            val currentArrow = turnArrowHolder[0]
            if (desiredArrowPts.size < 2) {
                if (currentArrow != null) {
                    currentArrow.remove()
                    turnArrowHolder[0] = null
                }
                lastTurnArrowRendered[0] = null
                lastTurnArrowDark[0] = null
            } else if (
                lastTurnArrowRendered[0] != desiredArrowPts ||
                lastTurnArrowDark[0] != darkMap ||
                currentArrow == null
            ) {
                val arrowLatLngs = desiredArrowPts.mapNotNull { pt ->
                    if (pt.lat.isFinite() && pt.lng.isFinite() &&
                        pt.lat in -90.0..90.0 && pt.lng in -180.0..180.0
                    ) {
                        LatLng(pt.lat, pt.lng)
                    } else {
                        null
                    }
                }
                if (arrowLatLngs.size >= 2) {
                    if (currentArrow != null && lastTurnArrowDark[0] == darkMap) {
                        runCatching { currentArrow.points = arrowLatLngs }
                    } else {
                        currentArrow?.remove()
                        val sideColor = if (darkMap) 0xFF3A8CFF.toInt() else 0xFF1368CF.toInt()
                        turnArrowHolder[0] = runCatching {
                            aMap.addNavigateArrow(
                                NavigateArrowOptions()
                                    .addAll(arrowLatLngs)
                                    .width(navRouteWidth * 0.72f)
                                    .topColor(android.graphics.Color.WHITE)
                                    .sideColor(sideColor)
                                    .set3DModel(true)
                                    .zIndex(12f)
                                    .visible(true),
                            )
                        }.getOrNull()
                    }
                    lastTurnArrowRendered[0] = desiredArrowPts
                    lastTurnArrowDark[0] = darkMap
                } else {
                    currentArrow?.remove()
                    turnArrowHolder[0] = null
                    lastTurnArrowRendered[0] = null
                }
            }

            // Minimal speed-camera markers: sync only when settled (never on expand/collapse Frame 0).
            if (interactive || homeSettled || preview) {
                val visibleCameras = if (interactive && !preview) {
                    cameras.filter {
                        it.type.isSpeedEnforcement &&
                            it.latitude.isFinite() && it.longitude.isFinite() &&
                            (it.latitude != 0.0 || it.longitude != 0.0)
                    }.take(8)
                } else {
                    emptyList()
                }
                val camSig = visibleCameras.joinToString("|") {
                    "${(it.latitude * 1e5).roundToInt()},${(it.longitude * 1e5).roundToInt()},${it.speedLimit ?: 0}"
                }
                if (lastCameraSignature[0] != camSig) {
                    lastCameraSignature[0] = camSig
                    cameraMarkers.forEach { it.remove() }
                    cameraMarkers.clear()
                    visibleCameras.forEach { cam ->
                        val icon = cameraPinCache.getOrPut(cam.speedLimit) {
                            BitmapDescriptorFactory.fromBitmap(
                                cameraPinBitmap(context, cam.speedLimit, colors.red.toArgb()),
                            )
                        }
                        aMap.addMarker(
                            MarkerOptions()
                                .position(LatLng(cam.latitude, cam.longitude))
                                .icon(icon)
                                .anchor(0.5f, 0.5f)
                                .zIndex(9f)
                                .setFlat(true),
                        )?.let { cameraMarkers += it }
                    }
                }
            }

            // Car position marker (screen-facing circular puck + compass ring in nav so steeper
            // 3D tilts like 58° never squash the disc into an oval; flat blue dot in browse).
            val activeVisualPose = if (navActive) navVisualPose[0] else null
            val activeBrowsePoint = if (!navActive && !preview) browseSmoother.current else null
            val target = when {
                activeVisualPose != null -> LatLng(activeVisualPose.lat, activeVisualPose.lng)
                navActive && navCarPose.valid -> LatLng(navCarPose.lat, navCarPose.lng)
                activeBrowsePoint != null -> LatLng(activeBrowsePoint.lat, activeBrowsePoint.lng)
                else -> mapTargetGcj02(latitude, longitude)
            }
            val activeCarBearing = when {
                activeVisualPose != null -> activeVisualPose.bearing
                navActive && navCarPose.valid -> navCarPose.bearing
                else -> 0f
            }
            val camBearingNow = if (drivingInterpolating.get()) {
                lastCameraBearing[0]
            } else {
                val liveBearing = runCatching { aMap.cameraPosition?.bearing }.getOrNull()
                    ?.takeIf { it.isFinite() }
                    ?: lastCameraBearing[0]
                lastCameraBearing[0] = liveBearing
                liveBearing
            }
            val marker = markerHolder[0]
            val compassMarker = compassMarkerHolder[0]
            if ((!hasPosition && !navCarPose.valid && activeVisualPose == null) || target == null) {
                marker?.remove()
                markerHolder[0] = null
                lastMarkerTarget[0] = null
                lastMarkerNavMode[0] = null
                lastMarkerAngle[0] = Float.NaN
                compassMarker?.remove()
                compassMarkerHolder[0] = null
                lastCompassAngle[0] = Float.NaN
                lastCompassDark[0] = null
                return@AndroidView
            }

            // True-North compass ring surrounds the car puck during 3D driving view.
            val showCompass = navActive && !navFullView
            val desiredCompassAngle = AmapNavRouteVisuals.toAmapScreenMarkerAngle(0f, camBearingNow)
            if (showCompass) {
                if (compassMarker == null) {
                    compassMarkerHolder[0] = aMap.addMarker(
                        MarkerOptions()
                            .position(target)
                            .icon(navCompassIcon)
                            .anchor(0.5f, 0.5f)
                            .rotateAngle(desiredCompassAngle)
                            .zIndex(13f)
                            .setFlat(false),
                    )
                    lastCompassAngle[0] = desiredCompassAngle
                    lastCompassDark[0] = darkMap
                } else {
                    if (!drivingInterpolating.get() && lastMarkerTarget[0] != target) {
                        compassMarker.position = target
                    }
                    if (!drivingInterpolating.get() &&
                        (!lastCompassAngle[0].isFinite() || abs(desiredCompassAngle - lastCompassAngle[0]) >= 0.2f)
                    ) {
                        compassMarker.rotateAngle = desiredCompassAngle
                        lastCompassAngle[0] = desiredCompassAngle
                    }
                    if (lastCompassDark[0] != darkMap) {
                        compassMarker.setIcon(navCompassIcon)
                        lastCompassDark[0] = darkMap
                    }
                }
            } else if (compassMarker != null) {
                compassMarker.remove()
                compassMarkerHolder[0] = null
                lastCompassAngle[0] = Float.NaN
                lastCompassDark[0] = null
            }

            val desiredAngle = if (navActive && (activeVisualPose != null || navCarPose.valid)) {
                AmapNavRouteVisuals.toAmapScreenMarkerAngle(activeCarBearing, camBearingNow)
            } else {
                0f
            }
            val desiredIcon = if (navActive) navCarPuckIcon else markerIcon
            val desiredZ = if (navActive) 14f else 10f
            val desiredFlat = !navActive
            if (marker == null) {
                markerHolder[0] = aMap.addMarker(
                    MarkerOptions()
                        .position(target)
                        .icon(desiredIcon)
                        .anchor(0.5f, 0.5f)
                        .rotateAngle(desiredAngle)
                        .zIndex(desiredZ)
                        .setFlat(desiredFlat),
                )
                lastMarkerTarget[0] = target
                lastMarkerNavMode[0] = navActive
                lastMarkerAngle[0] = desiredAngle
            } else {
                if (lastMarkerNavMode[0] != navActive) {
                    marker.setFlat(desiredFlat)
                    marker.setIcon(desiredIcon)
                    marker.zIndex = desiredZ
                    lastMarkerNavMode[0] = navActive
                    marker.rotateAngle = desiredAngle
                    lastMarkerAngle[0] = desiredAngle
                } else if (!drivingInterpolating.get() &&
                    (!lastMarkerAngle[0].isFinite() || abs(desiredAngle - lastMarkerAngle[0]) >= 0.2f)
                ) {
                    marker.rotateAngle = desiredAngle
                    lastMarkerAngle[0] = desiredAngle
                }
                val markerInterpolatingNow = if (navActive) {
                    drivingInterpolating.get()
                } else {
                    browseMarkerInterpolating.get()
                }
                if (!markerInterpolatingNow && lastMarkerTarget[0] != target) {
                    marker.position = target
                    lastMarkerTarget[0] = target
                }
            }
        },
    )
}

private fun findTextureView(view: View?): TextureView? {
    if (view == null) return null
    if (view is TextureView) return view
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) {
            findTextureView(view.getChildAt(i))?.let { return it }
        }
    }
    return null
}

private fun captureCurrentMapFrame(view: TextureMapView): ImageBitmap? = runCatching {
    val tv = findTextureView(view) ?: return@runCatching null
    if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return@runCatching null
    val w = (tv.width / 2).coerceAtLeast(1)
    val h = (tv.height / 2).coerceAtLeast(1)
    tv.getBitmap(w, h)?.asImageBitmap()
}.getOrNull()

private suspend fun awaitPreviewTilesReady(aMap: AMap): Boolean {
    val deadline = SystemClock.elapsedRealtime() + PREVIEW_TILE_SETTLE_TIMEOUT_MS
    delay(PREVIEW_TILE_FIRST_PROBE_DELAY_MS)
    var consecutiveReady = 0
    while (currentCoroutineContext().isActive && SystemClock.elapsedRealtime() < deadline) {
        val remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
        val probeBudget = minOf(PREVIEW_TILE_PROBE_TIMEOUT_MS, remaining)
        val renderedComplete = withTimeoutOrNull(probeBudget) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val settled = AtomicBoolean(false)
                val ok = runCatching {
                    aMap.getMapScreenShot(object : AMap.OnMapScreenShotListener {
                        override fun onMapScreenShot(bitmap: Bitmap?) = Unit

                        override fun onMapScreenShot(bitmap: Bitmap?, status: Int) {
                            if (settled.compareAndSet(false, true) && cont.isActive) {
                                cont.resume(status == 1)
                            }
                        }
                    })
                }.isSuccess
                if (!ok && settled.compareAndSet(false, true) && cont.isActive) {
                    cont.resume(true)
                }
            }
        }
        if (renderedComplete == true) {
            consecutiveReady += 1
            if (consecutiveReady >= PREVIEW_TILE_REQUIRED_CONFIRMATIONS) {
                return true
            }
            val afterConfirmRemaining = deadline - SystemClock.elapsedRealtime()
            if (afterConfirmRemaining <= 0L) break
            delay(minOf(PREVIEW_TILE_CONFIRM_DELAY_MS, afterConfirmRemaining))
        } else {
            consecutiveReady = 0
            val afterProbeRemaining = deadline - SystemClock.elapsedRealtime()
            if (afterProbeRemaining <= 0L) break
            delay(minOf(PREVIEW_TILE_RETRY_DELAY_MS, afterProbeRemaining))
        }
    }
    return false
}

private fun setInteractive(settings: UiSettings, interactive: Boolean) {
    settings.isScrollGesturesEnabled = interactive
    settings.isZoomGesturesEnabled = interactive
    settings.isRotateGesturesEnabled = interactive
    settings.isTiltGesturesEnabled = false
}

private fun mapTargetGcj02(latitude: Double, longitude: Double): LatLng? {
    if (latitude == 0.0 && longitude == 0.0) return null
    val (gLat, gLng) = CoordUtil.wgs84ToGcj02(latitude, longitude)
    if (!gLat.isFinite() || !gLng.isFinite()) return null
    return LatLng(gLat, gLng)
}

private fun locationDot(context: Context, color: Int): Bitmap {
    val size = (36 * context.resources.displayMetrics.density).toInt().coerceAtLeast(24)
    val bitmap = createBitmap(size, size)
    val canvas = AndroidCanvas(bitmap)
    val center = size / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = ColorUtils.setAlphaComponent(color, 48)
    canvas.drawCircle(center, center, center, paint)
    paint.color = color
    canvas.drawCircle(center, center, center * 0.54f, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = center * 0.18f
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(center, center, center * 0.54f, paint)
    return bitmap
}

/**
 * 3D-styled navigation car puck: soft radial shadow, crisp white circular disc with subtle
 * bevel shading, and a two-tone faceted directional arrow pointing upward (North at 0 deg).
 */
private fun navCarPuckBitmap(context: Context): Bitmap {
    val d = context.resources.displayMetrics.density
    val size = (58 * d).toInt().coerceAtLeast(48)
    val bitmap = createBitmap(size, size)
    val canvas = AndroidCanvas(bitmap)
    val cx = size / 2f
    val cy = size / 2f
    val discR = 19.5f * d
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Soft radial drop shadow beneath the puck.
    paint.shader = RadialGradient(
        cx,
        cy + 1.5f * d,
        discR + 7.5f * d,
        intArrayOf(0x4A000000, 0x22000000, 0x00000000),
        floatArrayOf(0.58f, 0.80f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawCircle(cx, cy + 1.5f * d, discR + 7.5f * d, paint)
    paint.shader = null

    // White circular disc with subtle top-to-bottom lighting gradient.
    paint.shader = LinearGradient(
        cx,
        cy - discR,
        cx,
        cy + discR,
        0xFFFFFFFF.toInt(),
        0xFFECEFF4.toInt(),
        Shader.TileMode.CLAMP,
    )
    canvas.drawCircle(cx, cy, discR, paint)
    paint.shader = null

    // Crisp outer rim stroke.
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1.1f * d
    paint.color = 0x28000000
    canvas.drawCircle(cx, cy, discR - paint.strokeWidth / 2f, paint)

    // Two-tone faceted navigation chevron arrow centered in the puck (pointing up).
    val tipY = cy - discR * 0.56f
    val tailY = cy + discR * 0.44f
    val notchY = cy + discR * 0.21f
    val wingX = discR * 0.44f

    val leftWing = AndroidPath().apply {
        moveTo(cx, tipY)
        lineTo(cx - wingX, tailY)
        lineTo(cx, notchY)
        close()
    }
    val rightWing = AndroidPath().apply {
        moveTo(cx, tipY)
        lineTo(cx + wingX, tailY)
        lineTo(cx, notchY)
        close()
    }
    paint.style = Paint.Style.FILL
    paint.color = 0xFF3A424E.toInt()
    canvas.drawPath(leftWing, paint)
    paint.color = 0xFF7B8594.toInt()
    canvas.drawPath(rightWing, paint)
    return bitmap
}

/**
 * True-North flat compass ring surrounding the navigation car puck (`rotateAngle = 0`).
 * Revolves naturally with the 3D driving camera heading to indicate real world N/E/S/W.
 */
private fun navCompassRingBitmap(context: Context, darkMap: Boolean): Bitmap {
    val d = context.resources.displayMetrics.density
    val size = (122 * d).toInt().coerceAtLeast(96)
    val bitmap = createBitmap(size, size)
    val canvas = AndroidCanvas(bitmap)
    val cx = size / 2f
    val cy = size / 2f
    val ringR = 40f * d

    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * d
        color = if (darkMap) 0x55E6ECF5 else 0x42242C38
    }
    canvas.drawCircle(cx, cy, ringR, ringPaint)

    // Subtle 45-degree minor ticks.
    val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * d
        strokeCap = Paint.Cap.ROUND
        color = if (darkMap) 0x6CE6ECF5 else 0x52242C38
    }
    val diag = 0.70710677f
    val innerT = ringR - 2.5f * d
    val outerT = ringR + 2.5f * d
    for (sx in listOf(-1f, 1f)) {
        for (sy in listOf(-1f, 1f)) {
            canvas.drawLine(
                cx + sx * diag * innerT,
                cy + sy * diag * innerT,
                cx + sx * diag * outerT,
                cy + sy * diag * outerT,
                tickPaint,
            )
        }
    }

    val labelR = ringR + 10.5f * d
    val textColor = if (darkMap) 0xFFE6ECF5.toInt() else 0xFF2B3340.toInt()
    val northColor = if (darkMap) 0xFFFF6B5E.toInt() else 0xFFD93829.toInt()
    val haloColor = if (darkMap) 0xD011161F.toInt() else 0xE6FFFFFF.toInt()

    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.2f * d
        strokeJoin = Paint.Join.ROUND
        color = haloColor
        textAlign = Paint.Align.CENTER
        textSize = 11.5f * d
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        textSize = 11.5f * d
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val fm = textPaint.fontMetrics
    val baselineShift = -(fm.ascent + fm.descent) / 2f

    fun drawCardinal(label: String, x: Float, y: Float, color: Int) {
        canvas.drawText(label, x, y + baselineShift, haloPaint)
        textPaint.color = color
        canvas.drawText(label, x, y + baselineShift, textPaint)
    }

    drawCardinal("北", cx, cy - labelR, northColor)
    drawCardinal("南", cx, cy + labelR, textColor)
    drawCardinal("西", cx - labelR, cy, textColor)
    drawCardinal("东", cx + labelR, cy, textColor)
    return bitmap
}

/**
 * Vertical repeating ribbon texture for AMap `Polyline` (`y = 0` points forward along the route):
 * anti-aliased edge padding, darker side borders, traffic fill, and crisp white forward chevron.
 */
private fun navRouteStripBitmap(
    fillColor: Int,
    borderColor: Int,
    withChevron: Boolean,
): Bitmap {
    val w = 64
    val h = 128
    val bitmap = createBitmap(w, h)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Outer darker border band (with 4px transparent margin on left/right for clean GL AA).
    paint.style = Paint.Style.FILL
    paint.color = borderColor
    canvas.drawRect(4f, 0f, (w - 4).toFloat(), h.toFloat(), paint)

    // Inner traffic fill band.
    paint.color = fillColor
    canvas.drawRect(11f, 0f, (w - 11).toFloat(), h.toFloat(), paint)

    if (withChevron) {
        // Verified against bundled `assets/tracelinetexture.png` and device screenshots:
        // y = 0 points forward along the polyline, so the white chevron points upward.
        val chevron = AndroidPath().apply {
            moveTo(20f, 76f)
            lineTo(32f, 50f)
            lineTo(44f, 76f)
        }
        val chevronPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5.4f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = 0xEBFFFFFF.toInt()
        }
        canvas.drawPath(chevron, chevronPaint)
    }
    return bitmap
}

private fun destinationDot(context: Context, color: Int): Bitmap {
    val size = (36 * context.resources.displayMetrics.density).toInt().coerceAtLeast(24)
    val bitmap = createBitmap(size, size)
    val canvas = AndroidCanvas(bitmap)
    val center = size / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = ColorUtils.setAlphaComponent(color, 48)
    canvas.drawCircle(center, center, center, paint)
    paint.color = color
    canvas.drawCircle(center, center, center * 0.54f, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = center * 0.18f
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(center, center, center * 0.54f, paint)
    paint.style = Paint.Style.FILL
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(center, center, center * 0.20f, paint)
    return bitmap
}

/** Minimalist circular speed-camera marker (shows limit number inside when known). */
private fun cameraPinBitmap(context: Context, limit: Int?, redColor: Int): Bitmap {
    val d = context.resources.displayMetrics.density
    val size = (30 * d).toInt().coerceAtLeast(24)
    val bitmap = createBitmap(size, size)
    val canvas = AndroidCanvas(bitmap)
    val c = size / 2f
    val r = c * 0.86f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(c, c, r, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = (2.6f * d)
    paint.color = redColor
    canvas.drawCircle(c, c, r - paint.strokeWidth / 2f, paint)
    if (limit != null && limit > 0) {
        paint.style = Paint.Style.FILL
        paint.color = 0xFF111111.toInt()
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        paint.textSize = if (limit >= 100) 9.5f * d else 11f * d
        val fm = paint.fontMetrics
        canvas.drawText(limit.toString(), c, c - (fm.ascent + fm.descent) / 2f, paint)
    } else {
        paint.style = Paint.Style.FILL
        paint.color = redColor
        canvas.drawCircle(c, c, c * 0.26f, paint)
    }
    return bitmap
}

internal fun resolveStyleMenuOpen(currentlyOpen: Boolean, chromeActive: Boolean): Boolean =
    currentlyOpen && chromeActive

@Composable
fun MapChrome(
    speedKmh: Int,
    over: Boolean,
    limit: Int?,
    trafficLight: TrafficLightInfo?,
    showSpeed: Boolean,
    trafficEnabled: Boolean,
    onToggleTraffic: () -> Unit,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onRecenter: () -> Unit,
    mapStyle: String = AmapMapStyle.STYLE_VELORA,
    onSelectMapStyle: (String) -> Unit = {},
    chromeActive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val hasValidLimit = limit != null && limit > 0
    var styleMenuOpen by remember { mutableStateOf(false) }

    // Never allow the style popover to stay stuck open when the persistent off-layout
    // MapChrome collapses or transitions into search/navigation.
    LaunchedEffect(chromeActive) {
        if (!chromeActive) styleMenuOpen = false
    }
    BackHandler(enabled = resolveStyleMenuOpen(styleMenuOpen, chromeActive)) {
        styleMenuOpen = false
    }

    Box(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(start = SlmSpace.screenH, end = SlmSpace.screenH, top = SlmSpace.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SlmSpace.sm),
            ) {
                CollapseButton(onClose)
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .height(SlmSpace.touchMin)
                        .slmFloatingCard(shape = SlmShapes.pill, strongBorder = true)
                        .slmPressable(
                            onClickLabel = "搜索目的地",
                            onClick = onOpenSearch,
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    SearchGlyph(color = colors.muted)
                    Text(
                        text = "搜索目的地",
                        color = colors.text,
                        style = SlmTypography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                SettingsButton(onClick = onOpenSettings, size = SlmSpace.touchMin)
            }

            TrafficLightCapsule(
                info = trafficLight,
                compact = true,
                fromTop = true,
                active = chromeActive,
            )
        }

        if (showSpeed || hasValidLimit) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = SlmSpace.screenH, bottom = 18.dp)
                    .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
                    .animateContentSize(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring()))
                    .slmPressable(
                        onClickLabel = "返回巡航仪表盘",
                        onClick = onClose,
                    )
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showSpeed) {
                    Column {
                        Text(
                            text = speedKmh.toString(),
                            color = if (over) colors.red else colors.text,
                            style = SlmTypeTokens.heroNumber(36.sp, FontWeight.Light),
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = "KM/H",
                            color = colors.muted,
                            style = SlmTypography.labelSmall.copy(letterSpacing = 1.5.sp),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(top = 3.dp, start = 0.75.dp),
                        )
                    }
                    if (hasValidLimit) {
                        Spacer(Modifier.width(14.dp))
                    }
                }
                MiniLimitSign(limit, size = 46.dp)
            }
        }

        val effectiveMenuOpen = resolveStyleMenuOpen(styleMenuOpen, chromeActive)
        if (effectiveMenuOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { styleMenuOpen = false },
                    ),
            )
        }

        if (!AmapSdk.available) {
            MapLegend(
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = SlmSpace.screenH, bottom = 18.dp),
            )
        } else {
            AnimatedVisibility(
                visible = effectiveMenuOpen,
                enter = fadeIn(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)) +
                    scaleIn(
                        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring),
                        initialScale = 0.92f,
                        transformOrigin = TransformOrigin(1f, 0.85f),
                    ),
                exit = fadeOut(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)) +
                    scaleOut(
                        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec),
                        targetScale = 0.94f,
                        transformOrigin = TransformOrigin(1f, 0.85f),
                    ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = SlmSpace.screenH + 58.dp, bottom = 84.dp),
            ) {
                MapStylePopover(
                    selectedStyleId = AmapMapStyle.normalize(mapStyle),
                    onSelect = { styleId ->
                        onSelectMapStyle(styleId)
                        styleMenuOpen = false
                    },
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = SlmSpace.screenH, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MapStyleButton(
                    expanded = effectiveMenuOpen,
                    onClick = { styleMenuOpen = !styleMenuOpen },
                )
                TrafficToggleButton(
                    enabled = trafficEnabled,
                    onClick = {
                        styleMenuOpen = false
                        onToggleTraffic()
                    },
                )
                LocateButton(
                    onClick = {
                        styleMenuOpen = false
                        onRecenter()
                    },
                )
            }
        }
    }
}

@Composable
private fun MapStyleButton(
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val colorSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)
    val borderColor by animateColorAsState(
        targetValue = if (expanded) colors.accent else colors.hairlineStrong,
        animationSpec = colorSpec,
        label = "styleBtnBorder",
    )
    val iconTint by animateColorAsState(
        targetValue = if (expanded) colors.accent else colors.text,
        animationSpec = colorSpec,
        label = "styleBtnTint",
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .slmFloatingCard(shape = CircleShape, strongBorder = true)
            .background(if (expanded) colors.accentDim else Color.Transparent, CircleShape)
            .border(if (expanded) 1.dp else 0.5.dp, borderColor, CircleShape)
            .semantics {
                contentDescription = "底图风格"
                stateDescription = if (expanded) "已展开" else "已收起"
            }
            .slmPressable(
                role = Role.Button,
                onClickLabel = "切换底图风格",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(20.dp)
                .drawWithCache {
                    val strokeW = 1.8.dp.toPx()
                    val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val cx = size.width * 0.5f
                    val topDiamond = Path().apply {
                        moveTo(cx, size.height * 0.14f)
                        lineTo(size.width * 0.90f, size.height * 0.38f)
                        lineTo(cx, size.height * 0.62f)
                        lineTo(size.width * 0.10f, size.height * 0.38f)
                        close()
                    }
                    val midLayer = Path().apply {
                        moveTo(size.width * 0.12f, size.height * 0.60f)
                        lineTo(cx, size.height * 0.80f)
                        lineTo(size.width * 0.88f, size.height * 0.60f)
                    }
                    onDrawBehind {
                        drawPath(topDiamond, color = iconTint, style = stroke)
                        drawPath(midLayer, color = iconTint, style = stroke)
                    }
                },
        )
    }
}

/**
 * Minimal concentric floating popover for quick base-map switching.
 * Concentric radii: 20dp outer (`SlmShapes.lg`) = 6dp padding + 14dp inner row (`SlmShapes.md`).
 */
@Composable
private fun MapStylePopover(
    selectedStyleId: String,
    onSelect: (String) -> Unit,
) {
    val colors = LocalSlmColors.current
    Column(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .widthIn(min = 148.dp)
            .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        AmapMapStyle.OPTIONS.forEach { option ->
            val selected = option.id == selectedStyleId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SlmSpace.touchMin)
                    .clip(SlmShapes.md)
                    .background(if (selected) colors.accentDim else Color.Transparent)
                    .slmPressable(
                        pressedScale = 0.97f,
                        role = Role.RadioButton,
                        onClickLabel = option.menuLabel,
                        onClick = { onSelect(option.id) },
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = option.menuLabel,
                    color = if (selected) colors.accent else colors.text,
                    style = SlmTypography.bodyMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
                if (selected) {
                    Spacer(Modifier.width(12.dp))
                    StyleCheckGlyph(color = colors.accent)
                }
            }
        }
    }
}

@Composable
private fun StyleCheckGlyph(color: Color) {
    Spacer(
        modifier = Modifier
            .size(14.dp)
            .drawWithCache {
                val stroke = Stroke(
                    width = 1.9.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
                val check = Path().apply {
                    moveTo(size.width * 0.16f, size.height * 0.52f)
                    lineTo(size.width * 0.42f, size.height * 0.78f)
                    lineTo(size.width * 0.86f, size.height * 0.24f)
                }
                onDrawBehind {
                    drawPath(check, color = color, style = stroke)
                }
            },
    )
}

@Composable
private fun TrafficToggleButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val colorSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)
    val borderColor by animateColorAsState(
        targetValue = if (enabled) colors.accent else colors.hairlineStrong,
        animationSpec = colorSpec,
        label = "trafficBtnBorder",
    )
    val housingTint by animateColorAsState(
        targetValue = if (enabled) colors.accent else colors.muted,
        animationSpec = colorSpec,
        label = "trafficBtnHousing",
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .slmFloatingCard(shape = CircleShape, strongBorder = true)
            .background(if (enabled) colors.accentDim else Color.Transparent, CircleShape)
            .border(if (enabled) 1.dp else 0.5.dp, borderColor, CircleShape)
            .semantics {
                contentDescription = "实时路况"
                stateDescription = if (enabled) "开" else "关"
            }
            .slmPressable(
                role = Role.Switch,
                onClickLabel = if (enabled) "关闭实时路况" else "开启实时路况",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val redDot = if (enabled) colors.red else colors.muted.copy(alpha = 0.72f)
        val amberDot = if (enabled) colors.amber else colors.muted.copy(alpha = 0.72f)
        val greenDot = if (enabled) colors.green else colors.muted.copy(alpha = 0.72f)
        Spacer(
            modifier = Modifier
                .size(20.dp)
                .drawWithCache {
                    val strokeW = 1.8.dp.toPx()
                    val stroke = Stroke(width = strokeW)
                    val boxW = size.width * 0.52f
                    val boxH = size.height * 0.90f
                    val left = (size.width - boxW) / 2f
                    val top = (size.height - boxH) / 2f
                    val corner = CornerRadius(boxW * 0.42f, boxW * 0.42f)
                    val cx = size.width / 2f
                    val dotR = size.width * 0.105f
                    onDrawBehind {
                        drawRoundRect(
                            color = housingTint,
                            topLeft = Offset(left, top),
                            size = Size(boxW, boxH),
                            cornerRadius = corner,
                            style = stroke,
                        )
                        drawCircle(color = redDot, radius = dotR, center = Offset(cx, top + boxH * 0.25f))
                        drawCircle(color = amberDot, radius = dotR, center = Offset(cx, top + boxH * 0.50f))
                        drawCircle(color = greenDot, radius = dotR, center = Offset(cx, top + boxH * 0.75f))
                    }
                },
        )
    }
}

@Composable
private fun SearchGlyph(color: Color) {
    Spacer(
        modifier = Modifier
            .size(15.dp)
            .drawWithCache {
                val r = size.minDimension * 0.34f
                val cx = size.width * 0.44f
                val cy = size.height * 0.44f
                val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                val handleStart = Offset(cx + r * 0.72f, cy + r * 0.72f)
                val handleEnd = Offset(size.width * 0.88f, size.height * 0.88f)
                onDrawBehind {
                    drawCircle(color = color, radius = r, center = Offset(cx, cy), style = stroke)
                    drawLine(
                        color = color,
                        start = handleStart,
                        end = handleEnd,
                        strokeWidth = stroke.width,
                        cap = StrokeCap.Round,
                    )
                }
            },
    )
}

@Composable
private fun LocateButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalSlmColors.current
    val tint = colors.accent
    Box(
        modifier = modifier
            .size(48.dp)
            .slmFloatingCard(shape = CircleShape, strongBorder = true)
            .semantics { contentDescription = "回到当前位置" }
            .slmPressable(
                onClickLabel = "回到当前位置",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(22.dp)
                .drawWithCache {
                    val r = size.minDimension / 2f
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val strokeW = 2.dp.toPx()
                    val stroke = Stroke(strokeW)
                    val ticks = listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f).map { (dx, dy) ->
                        Offset(c.x + dx * r * 0.62f, c.y + dy * r * 0.62f) to
                            Offset(c.x + dx * r * 0.98f, c.y + dy * r * 0.98f)
                    }
                    onDrawBehind {
                        drawCircle(color = tint, radius = r * 0.42f, center = c, style = stroke)
                        drawCircle(color = tint, radius = r * 0.11f, center = c)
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
    }
}

@Composable
private fun CollapseButton(onClose: () -> Unit) {
    val colors = LocalSlmColors.current
    val iconColor = colors.text
    Box(
        modifier = Modifier
            .size(SlmSpace.touchMin)
            .slmFloatingCard(shape = CircleShape, strongBorder = true)
            .semantics { contentDescription = "收起地图" }
            .slmPressable(
                onClickLabel = "收起地图",
                onClick = onClose,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(20.dp)
                .drawWithCache {
                    val path = Path().apply {
                        moveTo(size.width * 0.62f, size.height * 0.20f)
                        lineTo(size.width * 0.34f, size.height * 0.50f)
                        lineTo(size.width * 0.62f, size.height * 0.80f)
                    }
                    val stroke = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    onDrawBehind {
                        drawPath(path, iconColor, style = stroke)
                    }
                },
        )
    }
}

@Composable
private fun MapLegend(modifier: Modifier = Modifier) {
    val colors = LocalSlmColors.current
    Row(
        modifier = modifier
            .slmFloatingCard(shape = SlmShapes.md, strongBorder = false)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(width = 14.dp, height = 4.dp)
                .clip(CircleShape)
                .background(colors.accent),
        )
        Text(
            text = "当前路线",
            color = colors.muted,
            style = SlmTypography.labelSmall,
            maxLines = 1,
            softWrap = false,
        )
    }
}
