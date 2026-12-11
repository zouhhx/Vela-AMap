package com.zouhu.speedlimit.ui.screen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.baidu.mapapi.map.BaiduMap
import com.baidu.mapapi.map.BitmapDescriptorFactory
import com.baidu.mapapi.map.LogoPosition
import com.baidu.mapapi.map.MapStatus
import com.baidu.mapapi.map.MapStatusUpdateFactory
import com.baidu.mapapi.model.LatLngBounds
import com.baidu.mapapi.map.Marker
import com.baidu.mapapi.map.MarkerOptions
import com.baidu.mapapi.map.Polyline
import com.baidu.mapapi.map.PolylineOptions
import com.baidu.mapapi.map.TextureMapView
import com.baidu.mapapi.map.UiSettings
import com.baidu.mapapi.model.LatLng
import com.baidu.platform.comapi.map.MapStatus as NativeMapStatus
import com.zouhu.speedlimit.data.map.baidu.BaiduMapSdk
import com.zouhu.speedlimit.data.map.baidu.BaiduMappers
import com.zouhu.speedlimit.data.map.baidu.CoordUtil
import com.zouhu.speedlimit.data.map.baidu.MapImageCache
import com.zouhu.speedlimit.data.nav.MapSceneController
import com.zouhu.speedlimit.data.nav.NavCameraConfig
import com.zouhu.speedlimit.data.nav.NavTrace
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

// Keep the on-screen content scale identical in home and detail. In portrait the
// home map is rendered at zoom 18 and downscaled by 0.38, so the detail render
// zoom must be 18 + log2(0.38) = 16.604. Landscape home is translation-only
// (scale 1), so its detail zoom is 18.
private const val HOME_MAP_ZOOM = 18f
// Synced to SlmMotion.MapTransitionSpring(1.0f, 170f) velvety settling window (~580 ms).
private const val MAP_ZOOM_ANIM_MS = 580
private const val MAP_RECENTER_ANIM_MS = 450
/** Short settle delay before capturing a fresh home-corner edge blur snapshot. */
private const val HOME_SNAPSHOT_DELAY_MS = 60L
/** Symmetric 2D <-> 3D inverse-trajectory glide duration for navigation overview. */
private const val NAV_OVERVIEW_ANIM_MS = 480
private val NavOverviewEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
/** Preview before the route arrives: roughly "city block" level, not Baidu's default. */
private const val PREVIEW_IDLE_ZOOM = 13f
/** Drag beyond this many pixels before we decide the engine is ignoring pans. */
private const val PAN_SLOP_PX = 12f
/** How long the guidance map stays where the user dragged it before gliding back. */
private const val NAV_DRAG_RECENTER_MS = 6_000L
/** Safety cap on a single-event pan step in degrees (prevents 3D horizon blow-up). */
private const val MAX_PAN_STEP_DEG = 0.25

private fun detailMapZoom(homeScale: Float): Float = HOME_MAP_ZOOM + log2(homeScale)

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
    /**
     * Continuous camera follow. False for a coarse (network) fix: a Wi-Fi position can
     * jump by hundreds of metres between updates, and chasing it looks like a broken map.
     */
    follow: Boolean = false,
    /** Horizontal accuracy, used to size the follow deadband. */
    accuracyM: Float = 0f,
    route: List<NavPoint> = emptyList(),
    fitRoute: Boolean = false,
    preview: Boolean = false,
    resetKey: Int = 0,
    navActive: Boolean = false,
    /** True while the navi HUD is showing the whole-route overview (VA-F08). */
    navFullView: Boolean = false,
    /** Persisted navigation camera height mode ("auto" | "high" | "standard" | "close"). */
    navCameraHeight: String = NavCameraConfig.MODE_AUTO,
    /** Invoked once the 3D glide-in animation finishes when exiting overview. */
    onFinishExitFullView: () -> Unit = {},
    /** Invoked immediately when the user touches/pans/pinches the map during guidance. */
    onNavUserGesture: () -> Unit = {},
    /** Whether the Baidu base map should render in dark theme (theme 21) vs day (theme 1). */
    darkMap: Boolean = LocalSlmDarkTheme.current,
    /** Live traffic overlay for the expanded browse map; always off on the home corner map. */
    trafficEnabled: Boolean = false,
    recenterKey: Int = 0,
    recenterZoomReset: Boolean = true,
    /** Incremented by the nav HUD's conditional recenter button to return smoothly to car-follow. */
    navRecenterKey: Int = 0,
    /** Emits true while the user has panned/pinched away from nav car-follow (outside overview). */
    onNavBrowseChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val liveMap = BaiduMapSdk.available
    // The static-image fallback only exists for builds without the Android map AK/SDK.
    val canLoadStatic = !liveMap && ak.isNotBlank() && hasPosition
    val centerLat = remember(loadStatic, canLoadStatic) { latitude }
    val centerLng = remember(loadStatic, canLoadStatic) { longitude }
    val cacheKey = remember(ak, centerLat, centerLng) {
        "$ak:${(centerLat * 200).roundToInt()}:${(centerLng * 200).roundToInt()}"
    }
    var image by remember(cacheKey) { mutableStateOf(MapImageCache.get(cacheKey)) }

    LaunchedEffect(cacheKey, canLoadStatic, loadStatic) {
        if (!canLoadStatic || !loadStatic || image != null) return@LaunchedEffect
        // Legacy fallback only: prefetch while expanding, display after it settles.
        val loaded = withContext(Dispatchers.IO) {
            try {
                val (bdLat, bdLng) = CoordUtil.wgs84ToBd09(centerLat, centerLng)
                val url = "https://api.map.baidu.com/staticimage/v2?ak=$ak" +
                    "&center=$bdLng,$bdLat&zoom=16&width=1024&height=1024" +
                    "&markers=$bdLng,$bdLat&markerStyles=l,A"
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 8_000
                }
                try {
                    val code = connection.responseCode
                    if (code != HttpURLConnection.HTTP_OK) {
                        Log.w("MapScreen", "Static map HTTP failure code=$code")
                        NavTrace.log("MAP_STATIC", "http_error code=$code")
                        null
                    } else {
                        val contentType = connection.contentType.orEmpty()
                        val decoded = connection.inputStream.use { BitmapFactory.decodeStream(it) }
                        if (decoded == null) {
                            // Baidu returns HTTP 200 JSON/text when AK is invalid or quota is exceeded.
                            Log.w("MapScreen", "Static map decode failed (possible AK/quota error) contentType=$contentType")
                            NavTrace.log("MAP_STATIC", "ak_or_decode_error contentType=$contentType")
                        }
                        decoded
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (e: UnknownHostException) {
                Log.w("MapScreen", "Static map unreachable (no network): ${e.message}")
                NavTrace.log("MAP_STATIC", "no_network")
                null
            } catch (e: SocketTimeoutException) {
                Log.w("MapScreen", "Static map timed out: ${e.message}")
                NavTrace.log("MAP_STATIC", "timeout")
                null
            } catch (e: IOException) {
                Log.w("MapScreen", "Static map network I/O error: ${e.javaClass.simpleName}: ${e.message}")
                NavTrace.log("MAP_STATIC", "io_error=${e.javaClass.simpleName}")
                null
            } catch (e: Exception) {
                Log.w("MapScreen", "Static map unexpected error: ${e.javaClass.simpleName}: ${e.message}")
                NavTrace.log("MAP_STATIC", "error=${e.javaClass.simpleName}")
                null
            }
        }
        if (loaded != null) {
            MapImageCache.put(cacheKey, loaded)
            image = loaded
        }
    }

    val fallbackImage = if (!liveMap && showStatic) image else null
    val reducedMotion = rememberReducedMotion()
    var snapshot by remember { mutableStateOf<Bitmap?>(null) }
    var snapshotValid by remember { mutableStateOf(false) }
    var mapVisible by remember { mutableStateOf(false) }
    val revealAlpha by animateFloatAsState(
        targetValue = if (mapVisible) 1f else 0f,
        animationSpec = tween(280),
        label = "mapRevealAlpha",
    )
    // Snap out immediately when camera moves/invalidates so stale poses never ghost;
    // fade in gently (~180 ms) once a fresh pixel-aligned home snapshot lands.
    val blurReadyTarget = if (snapshotValid && snapshot != null && !loadStatic) 1f else 0f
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

    // A fix can flicker before the first reveal; never let an older location's
    // snapshot become the edge of a newer location.
    LaunchedEffect(hasPosition, mapVisible) {
        if (!mapVisible && !hasPosition) {
            snapshot = null
            snapshotValid = false
        }
    }

    Box(modifier.fillMaxSize().background(colors.mapBg)) {
        if (liveMap) {
            LiveBaiduMap(
                latitude = latitude,
                longitude = longitude,
                hasPosition = hasPosition,
                follow = follow,
                accuracyM = accuracyM,
                interactive = showStatic,
                detail = loadStatic,
                detailZoom = detailMapZoom(homeScale),
                mapAlpha = if (mapVisible) revealAlpha else 0.001f,
                edgeReady = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || snapshot != null,
                onSnapshot = { bitmap ->
                    if (mapVisible || hasPosition) {
                        snapshot = bitmap
                        snapshotValid = true
                    }
                },
                onSnapshotInvalidate = { snapshotValid = false },
                onRevealed = { mapVisible = true },
                route = route,
                fitRoute = fitRoute,
                preview = preview,
                resetKey = resetKey,
                navActive = navActive,
                navFullView = navFullView,
                navCameraHeight = navCameraHeight,
                onFinishExitFullView = onFinishExitFullView,
                onNavUserGesture = onNavUserGesture,
                darkMap = darkMap,
                trafficEnabled = trafficEnabled,
                recenterKey = recenterKey,
                recenterZoomReset = recenterZoomReset,
                navRecenterKey = navRecenterKey,
                onNavBrowseChanged = onNavBrowseChanged,
                modifier = Modifier.fillMaxSize(),
            )
            // Same edge treatment as before, but cloned from a snapshot of the live
            // map: 1/4 resolution + mask union keeps the RenderEffect cheap, and a
            // TextureView itself cannot be captured by Compose's blur layer. The
            // edge fade shares the map's reveal alpha and hides immediately whenever
            // the camera leaves the settled home pose (outer DstOut feathers cleanly).
            val edgeImage = snapshotImage
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !showStatic &&
                mapVisible &&
                edgeImage != null &&
                blurReadyAlpha > 0.001f
            ) {
                MapEdgeBlur(progress, revealAlpha * blurReadyAlpha) {
                    SnapshotVisual(edgeImage, Modifier.fillMaxSize())
                }
            }
        } else {
            Crossfade(
                targetState = fallbackImage,
                animationSpec = tween(280),
                label = "mapImage",
            ) { bitmap ->
                MapVisual(bitmap, Modifier.fillMaxSize())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !showStatic) {
                MapEdgeBlur(progress) {
                    MapVisual(fallbackImage, Modifier.fillMaxSize())
                }
            }
        }
    }
}

/**
 * Precomputed 64x64 union alpha mask reproducing (to-top-right ∪ to-right) without
 * stacking two separate blurred compositing layers or allocating Brushes per frame.
 */
private val MapEdgeUnionMask: ImageBitmap by lazy {
    val size = 64
    val bitmap = createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val v = y / (size - 1f)
        for (x in 0 until size) {
            val u = x / (size - 1f)
            // Diagonal gradient from bottom-left (0, 1) -> top-right (1, 0): 0..0.14 solid, 0.14..0.60 fade.
            val tDiag = (u + (1f - v)) * 0.5f
            val aDiag = when {
                tDiag <= 0.14f -> 1f
                tDiag >= 0.60f -> 0f
                else -> 1f - (tDiag - 0.14f) / (0.60f - 0.14f)
            }
            // Horizontal gradient from left (0) -> right (1): 0..0.07 solid, 0.07..0.48 fade.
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
    // Modifier.blur requires Android 12 (API 31, RenderEffect); on API 26–30 it silently
    // degrades into unblurred 4x-upscaled overlays. Fall back to the outer DstOut fade only.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    // Single 1/4-resolution blurred layer masked by the precomputed union alpha bitmap:
    // halves RenderEffect cost, avoids double-darkening the corner overlap, and allocates
    // zero Brush objects per frame during 120fps transitions.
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
private fun MapVisual(bitmap: Bitmap?, modifier: Modifier = Modifier) {
    if (bitmap != null) {
        Image(
            bitmap.asImageBitmap(),
            contentDescription = "当前地点地图",
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        MapBackdrop(modifier)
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
private fun LiveBaiduMap(
    latitude: Double,
    longitude: Double,
    hasPosition: Boolean,
    follow: Boolean,
    accuracyM: Float,
    interactive: Boolean,
    detail: Boolean,
    detailZoom: Float,
    mapAlpha: Float,
    edgeReady: Boolean,
    onSnapshot: (Bitmap) -> Unit,
    onSnapshotInvalidate: () -> Unit,
    onRevealed: () -> Unit,
    route: List<NavPoint> = emptyList(),
    fitRoute: Boolean = false,
    preview: Boolean = false,
    resetKey: Int = 0,
    navActive: Boolean = false,
    navFullView: Boolean = false,
    navCameraHeight: String = NavCameraConfig.MODE_AUTO,
    onFinishExitFullView: () -> Unit = {},
    onNavUserGesture: () -> Unit = {},
    darkMap: Boolean = false,
    trafficEnabled: Boolean = false,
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
    val reducedMotion = rememberReducedMotion()
    val reducedMotionNow by rememberUpdatedState(reducedMotion)
    val currentOnSnapshot by rememberUpdatedState(onSnapshot)
    val currentOnSnapshotInvalidate by rememberUpdatedState(onSnapshotInvalidate)
    val currentOnRevealed by rememberUpdatedState(onRevealed)
    val currentOnFinishExitFullView by rememberUpdatedState(onFinishExitFullView)
    val currentOnNavUserGesture by rememberUpdatedState(onNavUserGesture)
    val currentOnNavBrowseChanged by rememberUpdatedState(onNavBrowseChanged)
    val fullViewNow by rememberUpdatedState(navFullView)
    val navCameraHeightNow by rememberUpdatedState(navCameraHeight)
    val navActiveNow by rememberUpdatedState(navActive)
    val detailNow by rememberUpdatedState(detail)
    val previewNow by rememberUpdatedState(preview)
    val darkMapNow by rememberUpdatedState(darkMap)
    val trafficEnabledNow by rememberUpdatedState(trafficEnabled)
    val routeNow by rememberUpdatedState(route)
    val latNow by rememberUpdatedState(latitude)
    val lngNow by rememberUpdatedState(longitude)
    val markerIcon = remember(colors.mint) {
        BitmapDescriptorFactory.fromBitmap(locationDot(context, colors.mint.toArgb()))
    }
    val endMarkerIcon = remember(colors.red) {
        BitmapDescriptorFactory.fromBitmap(destinationDot(context, colors.red.toArgb()))
    }
    val mapHolder = remember { arrayOfNulls<TextureMapView>(1) }
    val markerHolder = remember { arrayOfNulls<Marker>(1) }
    val endMarkerHolder = remember { arrayOfNulls<Marker>(1) }
    val routeHolder = remember { arrayOfNulls<Polyline>(1) }
    /** Last point the camera was moved to, for the follow deadband. */
    val lastFollowed = remember { arrayOfNulls<LatLng>(1) }
    val routeWidth = remember { (5f * context.resources.displayMetrics.density).coerceAtLeast(4f) }
    val pendingSnapshot = remember { arrayOfNulls<Runnable>(1) }
    val snapshotGeneration = remember { AtomicInteger(0) }
    val firstFrameSeen = remember { AtomicBoolean(false) }
    val firstFrameNow = remember { AtomicBoolean(false) }
    val hasPositionNow = remember { AtomicBoolean(false) }
    val cameraMoving = remember { AtomicBoolean(false) }
    val gesturesOn = remember { booleanArrayOf(true) }
    // Navigation-only manual pan & overview state (see dispatchTouchEvent).
    val navNow = remember { booleanArrayOf(false) }
    val fullViewFlag = remember { booleanArrayOf(false) }
    val dragGen = remember { intArrayOf(0) }
    val dragX = remember { floatArrayOf(0f) }
    val dragY = remember { floatArrayOf(0f) }
    val activePointerId = remember { intArrayOf(MotionEvent.INVALID_POINTER_ID) }
    val multiTouchActive = remember { booleanArrayOf(false) }
    val selfPan = remember { booleanArrayOf(false) }
    val navBrowseUnlocked = remember { booleanArrayOf(false) }
    val lastReportedDetached = remember { booleanArrayOf(false) }
    val downTarget = remember { arrayOfNulls<LatLng>(1) }
    val savedDrivingStatus = remember { arrayOfNulls<MapStatus>(1) }
    val savedNativeDrivingStatus = remember { arrayOfNulls<NativeMapStatus>(1) }
    val gpsAtOverviewEnter = remember { arrayOfNulls<LatLng>(1) }
    val gpsAtBrowseUnlock = remember { arrayOfNulls<LatLng>(1) }
    val prevNavFullView = remember { booleanArrayOf(false) }
    val overviewGliding = remember { booleanArrayOf(false) }
    val lastInteractiveApplied = remember { arrayOfNulls<Boolean>(1) }
    val lastTrafficApplied = remember { arrayOfNulls<Boolean>(1) }
    val lastAppliedDarkMap = remember { arrayOfNulls<Boolean>(1) }
    val lastMarkerTarget = remember { arrayOfNulls<LatLng>(1) }
    val lastRouteRendered = remember { arrayOfNulls<List<NavPoint>>(1) }
    fun setNavBrowseUnlocked(unlocked: Boolean) {
        navBrowseUnlocked[0] = unlocked
        val detached = unlocked && navNow[0] && !fullViewFlag[0]
        if (lastReportedDetached[0] != detached) {
            lastReportedDetached[0] = detached
            currentOnNavBrowseChanged(detached)
        }
    }
    fun captureDrivingCamera(view: TextureMapView?) {
        val mapView = view ?: return
        if (!navActiveNow) return
        if (!NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = fullViewFlag[0],
                wasDetached = navBrowseUnlocked[0],
                isGliding = overviewGliding[0],
                hasExistingSnapshot = savedNativeDrivingStatus[0] != null,
            )
        ) {
            return
        }
        mapView.map.mapStatus?.let { cur ->
            if (cur.overlook < -10f && cur.zoom >= 15f) {
                savedDrivingStatus[0] = cur
            }
        }
        mapView.map.mapTextureView?.controller?.mapStatus?.let { ns ->
            if (ns.overlooking < -10.0 && ns.level >= 15f) {
                savedNativeDrivingStatus[0] = NativeMapStatus(ns)
            }
        }
    }
    var autoNavRecenterTick by remember { mutableIntStateOf(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val active = remember { booleanArrayOf(true) }
    var firstFrame by remember { mutableStateOf(false) }
    var revealStarted by remember { mutableStateOf(false) }
    var initialCameraSet by remember { mutableStateOf(false) }
    var zoomTransitionInitialized by remember { mutableStateOf(false) }
    var mapSize by remember { mutableStateOf(IntSize.Zero) }
    // The map view is created once and kept for the whole composition. AndroidView's
    // onRelease and the composition's onDispose can both run on teardown; this flag
    // makes the native pause/destroy idempotent instead of tearing down the shared
    // Baidu engine twice.
    val createdView = remember { arrayOfNulls<TextureMapView>(1) }
    val mapDestroyed = remember { AtomicBoolean(false) }
    fun destroyMapOnce(view: TextureMapView) {
        if (mapDestroyed.compareAndSet(false, true)) {
            // VA-M02 evidence: one create/destroy pair per view id, no double teardown.
            NavTrace.log("MAPVIEW", "destroy id=${System.identityHashCode(view)}")
            runCatching {
                markerHolder[0]?.remove()
                markerHolder[0] = null
                lastMarkerTarget[0] = null
                endMarkerHolder[0]?.remove()
                endMarkerHolder[0] = null
                view.onPause()
                view.onDestroy()
            }
            runCatching { markerIcon.recycle() }
            runCatching { endMarkerIcon.recycle() }
        }
    }
    val deliverSnapshot: (Bitmap, Int) -> Unit = { bitmap, generation ->
        scope.launch(Dispatchers.Default) {
            val source = if (bitmap.config == Bitmap.Config.HARDWARE) {
                runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: bitmap
            } else {
                bitmap
            }
            val width = (source.width / 4).coerceAtLeast(1)
            val height = (source.height / 4).coerceAtLeast(1)
            val scaled = runCatching { source.scale(width, height) }.getOrNull()
            withContext(Dispatchers.Main) {
                if (active[0] &&
                    !detailNow &&
                    !navActiveNow &&
                    !previewNow &&
                    !cameraMoving.get() &&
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
        if (!detailNow && !navActiveNow && !previewNow) {
            val generation = snapshotGeneration.incrementAndGet()
            val runnable = Runnable {
                pendingSnapshot[0] = null
                // Strictly capture only in settled home state: never pollute home's edge blur
                // with full-screen detail, navigation, preview, or mid-animation frames.
                if (active[0] &&
                    !detailNow &&
                    !navActiveNow &&
                    !previewNow &&
                    !cameraMoving.get() &&
                    firstFrameNow.get() &&
                    (hasPositionNow.get() || revealStarted)
                ) {
                    runCatching {
                        view.map.snapshot { bitmap ->
                            if (bitmap != null) deliverSnapshot(bitmap, generation)
                        }
                    }
                }
            }
            pendingSnapshot[0] = runnable
            view.postDelayed(runnable, delayMs)
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            val view = mapHolder[0] ?: return@LifecycleEventObserver
            when (event) {
                // Pause/resume TextureMapView on ON_STOP/ON_START rather than ON_PAUSE/ON_RESUME:
                // Baidu's GLTextureView.onPause() blocks the main thread on GLThreadShareLock.LOCK.wait()
                // until the GL thread finishes its frame, which used to stall startActivity(SettingsActivity)
                // before the new Activity could even launch.
                Lifecycle.Event.ON_START -> view.onResume()
                Lifecycle.Event.ON_STOP -> view.onPause()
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

    // Neutral loading surface until the map has both a first frame and a GPS fix,
    // and the snapshot for its edge is ready. Then map + blurred edge fade in over
    // the neutral surface as one crossfade.
    LaunchedEffect(firstFrame, hasPosition, edgeReady) {
        if (firstFrame && hasPosition && edgeReady && !revealStarted) {
            revealStarted = true
            currentOnRevealed()
            // Re-capture after reveal so the edge matches tiles that finished later.
            mapHolder[0]?.let { scheduleSnapshot(it, 200) }
        }
    }

    // Never hold the home surface hostage if the snapshot never arrives.
    LaunchedEffect(firstFrame, hasPosition) {
        if (firstFrame && hasPosition && !revealStarted) {
            delay(1_800)
            if (!revealStarted) {
                revealStarted = true
                currentOnRevealed()
                mapHolder[0]?.let { scheduleSnapshot(it, 250) }
            }
        }
    }

    // Do not keep the map hidden forever if the SDK never reports a first frame.
    LaunchedEffect(Unit) {
        delay(3_000)
        firstFrameNow.set(true)
        firstFrame = true
    }

    // First fix: establish the camera at the zoom for the current state. One-time
    // set while the map is still neutral/hidden; never a lower zoom.
    LaunchedEffect(hasPosition, detail, navActive) {
        if (!hasPosition || initialCameraSet || fitRoute || preview || navActive) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val target = mapTarget(latitude, longitude) ?: return@LaunchedEffect
        view.map.setMapStatus(
            MapStatusUpdateFactory.newLatLngZoom(
                target,
                if (detail) detailZoom else HOME_MAP_ZOOM,
            ),
        )
        initialCameraSet = true
    }

    // Explicit open/close only:
    // - Expanding animates render zoom so on-screen scale matches the home equivalent.
    // - Collapsing atomically restores BOTH home zoom and car center in a single native
    //   Baidu animation (falling back to zoomTo if no valid fix exists), eliminating the
    //   old zoomTo vs recenter race that left the mini-map stranded at an intermediate zoom.
    LaunchedEffect(detail, detailZoom) {
        if (!zoomTransitionInitialized) {
            zoomTransitionInitialized = true
            return@LaunchedEffect
        }
        if (!fitRoute && !preview && !navActive) {
            if (!initialCameraSet) return@LaunchedEffect
            val view = mapHolder[0] ?: return@LaunchedEffect
            invalidateSnapshot(view)
            if (detail) {
                view.map.animateMapStatus(
                    MapStatusUpdateFactory.zoomTo(detailZoom),
                    MAP_ZOOM_ANIM_MS,
                )
            } else {
                val target = mapTarget(latitude, longitude)
                val update = if (target != null) {
                    MapStatusUpdateFactory.newLatLngZoom(target, HOME_MAP_ZOOM)
                } else {
                    MapStatusUpdateFactory.zoomTo(HOME_MAP_ZOOM)
                }
                view.map.animateMapStatus(update, MAP_ZOOM_ANIM_MS)
                // Fallback capture in case the camera was already at exact (target, HOME_MAP_ZOOM)
                // and Baidu SDK skips firing onMapStatusChangeFinish; cancelled automatically if
                // Baidu does fire onMapStatusChangeStart.
                scheduleSnapshot(view, MAP_ZOOM_ANIM_MS.toLong() + HOME_SNAPSHOT_DELAY_MS)
            }
        }
    }

    // Recenter only after the shared-element transform settles, preserving the
    // current zoom so a manual zoom in detail is never overwritten by data or
    // lifecycle state changes. Route preview owns the camera instead; a GPS
    // recenter during preview would otherwise invalidate the fit.
    // Continuous position follow for home + detail (center only, zoom preserved).
    // Keyed on position so the mini-map tracks the car without opening the full map.
    //
    // Two guards keep a poor fix from dragging the camera around:
    //  - `follow` is false for coarse (network) fixes, which can jump hundreds of metres;
    //  - the camera only moves once the fix has moved further than its own error, so a
    //    stationary car with 40 m accuracy does not get a jittering map.
    LaunchedEffect(hasPosition, follow, latitude, longitude, fitRoute, preview, navActive) {
        // P5: during navigation the navi engine owns the camera (car lock + auto scale).
        // Our own per-sample recenter used to fight it every second — the map drifted
        // back and forth and manual pans were overridden. Hand ownership over instead
        // of trying to debounce.
        if (!hasPosition || !follow || fitRoute || preview || navActive) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val target = mapTarget(latitude, longitude) ?: return@LaunchedEffect
        val last = lastFollowed[0]
        if (last != null) {
            val moved = BaiduMappers.haversine(last.latitude, last.longitude, target.latitude, target.longitude)
            val deadband = maxOf(20.0, accuracyM.toDouble() * 0.8)
            if (moved < deadband) return@LaunchedEffect
        }
        lastFollowed[0] = target
        view.map.animateMapStatus(
            MapStatusUpdateFactory.newLatLng(target),
            MAP_RECENTER_ANIM_MS,
        )
    }

    // Route preview fit.
    //
    // This used to run inside AndroidView.update, which executes *before* the frame's
    // layout: it read the previous (taller) viewport, and the same frame then added the
    // route cards and shrank the map. The resulting zoom was too high, so the first
    // route was cropped top and bottom; switching routes re-fit against a settled
    // viewport and looked correct. Fit here instead, keyed on the *measured* size, with
    // a short debounce so a size change restarts the effect rather than fitting twice.
    LaunchedEffect(route, fitRoute, preview, mapSize, firstFrame) {
        if (!firstFrame || mapSize.width == 0 || mapSize.height == 0) return@LaunchedEffect
        val pts = route.map { LatLng(it.lat, it.lng) }.filter {
            it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
        }
        if (!fitRoute || pts.size < 2) {
            // Preview opens before the route exists: park on the car. Without this the
            // map shows Baidu's default centre (Beijing) until the first fit.
            if (preview) {
                val idleView = mapHolder[0]
                val target = mapTarget(latitude, longitude)
                if (idleView != null && target != null) {
                    runCatching {
                        idleView.map.setMapStatus(
                            MapStatusUpdateFactory.newLatLngZoom(target, PREVIEW_IDLE_ZOOM),
                        )
                    }
                }
            }
            if (fitRoute) NavTrace.log("FIT", "skip invalid points=${pts.size}/${route.size}")
            return@LaunchedEffect
        }
        // Debounce: layout settles a frame or two after the cards appear.
        delay(60)
        val view = mapHolder[0] ?: return@LaunchedEffect
        runCatching {
            val bounds = LatLngBounds.Builder().apply { pts.forEach { include(it) } }.build()
            // `newLatLngBounds(bounds, w, h)` fits the bounds into a w x h *pixel rect*
            // (there is no padding overload in 9.0.2). Pass the measured size minus a
            // visual margin.
            val margin = (28 * context.resources.displayMetrics.density).toInt()
            val fitW = (mapSize.width - margin * 2).coerceAtLeast(1)
            val fitH = (mapSize.height - margin * 2).coerceAtLeast(1)
            val applied = view.map.setMapStatus(
                MapStatusUpdateFactory.newLatLngBounds(bounds, fitW, fitH),
            )
            NavTrace.log(
                "FIT",
                "points=${pts.size}/${route.size} view=${mapSize.width}x${mapSize.height} " +
                    "fit=${fitW}x${fitH} applied=$applied zoom=${view.map.mapStatus?.zoom}",
            )
        }.onFailure {
            NavTrace.log("FIT", "failed ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    // P5 completeness: stop any in-flight cruise animation before the navi engine takes over,
    // without touching the camera when idle. Calling public BaiduMap.setMapStatus unconditionally
    // after manager.onCreate() fights the SDK's initial 3D setup and zeroes Baidu's native yOffset.
    LaunchedEffect(navActive) {
        if (!navActive) {
            dragGen[0]++
            navNow[0] = false
            setNavBrowseUnlocked(false)
            gpsAtBrowseUnlock[0] = null
            selfPan[0] = false
            multiTouchActive[0] = false
            activePointerId[0] = MotionEvent.INVALID_POINTER_ID
            return@LaunchedEffect
        }
        if (!cameraMoving.get()) {
            NavTrace.log("CAM", "handover to sdk, idle (no app camera write)")
            return@LaunchedEffect
        }
        val view = mapHolder[0] ?: return@LaunchedEffect
        runCatching {
            val ctrl = view.map.mapTextureView?.controller
            val nativeStatus = ctrl?.mapStatus
            if (ctrl != null && nativeStatus != null) {
                ctrl.setMapStatus(nativeStatus, false)
                NavTrace.log("CAM", "handover to sdk, stopped in-flight anim via native controller")
            }
        }
    }

    // Read-only diagnostic check after guidance settles. Do NOT call newLatLngZoom(17.5f)
    // here: writing a flat LatLngZoom overwrites Baidu's lane-level driving zoom (~19-20)
    // AND zeroes out the native bottom-center car yOffset, pulling the car to screen center.
    LaunchedEffect(navActive) {
        if (!navActive) return@LaunchedEffect
        delay(600)
        if (!fullViewNow) captureDrivingCamera(mapHolder[0])
        delay(900)
        if (!fullViewNow) captureDrivingCamera(mapHolder[0])
        val s1 = mapHolder[0]?.map?.mapStatus
        NavTrace.log(
            "CAM",
            "nav camera +1.5s fullView=$fullViewNow zoom=${s1?.zoom} overlook=${s1?.overlook} target=${s1?.target}",
        )
        delay(2_000)
        if (!fullViewNow) captureDrivingCamera(mapHolder[0])
        val s2 = mapHolder[0]?.map?.mapStatus
        NavTrace.log(
            "CAM",
            "nav camera +3.5s fullView=$fullViewNow zoom=${s2?.zoom} overlook=${s2?.overlook} target=${s2?.target}",
        )
    }

    // Symmetric navigation overview ("总览" <-> "跟随") camera orchestration (Plan A).
    // Both entering and exiting overview share the exact same 480 ms Mercator exponential-
    // coupling trajectory via native MapController.setMapStatus:
    //  - Entering overview skips Baidu's RGStateFullview (no city-wide traffic grid wipe/reload),
    //    lifting smoothly from the current live native MapStatus (even on mid-flight reversal)
    //    to the 2D north-up route bounds while preserving main-route congestion colors.
    //  - Exiting overview glides symmetrically back to the saved 3D driving pose + bottom-center
    //    yOffset/yScreenOffset before handing off to Baidu's RGStateCar3D.
    LaunchedEffect(navActive, navFullView) {
        if (!navActive) {
            savedDrivingStatus[0] = null
            savedNativeDrivingStatus[0] = null
            gpsAtOverviewEnter[0] = null
            prevNavFullView[0] = false
            overviewGliding[0] = false
            return@LaunchedEffect
        }
        dragGen[0]++
        selfPan[0] = false
        if (navFullView) {
            val wasFullView = prevNavFullView[0]
            val wasDetached = navBrowseUnlocked[0]
            prevNavFullView[0] = true
            fullViewFlag[0] = true
            setNavBrowseUnlocked(true)
            val view = mapHolder[0] ?: return@LaunchedEffect
            // Snapshot the pristine 3D driving pose before lifting off. Never overwrite an
            // existing driving snapshot if the user was already detached (e.g. pinched zoom),
            // reversing mid-flight, or no longer in 3D follow.
            if (NavCameraConfig.shouldCaptureDrivingPose(
                    wasFullView = wasFullView,
                    wasDetached = wasDetached,
                    isGliding = overviewGliding[0],
                    hasExistingSnapshot = savedNativeDrivingStatus[0] != null,
                )
            ) {
                if (gpsAtOverviewEnter[0] == null || savedNativeDrivingStatus[0] == null) {
                    gpsAtOverviewEnter[0] = mapTarget(latNow, lngNow)
                }
                view.map.mapStatus?.let { cur ->
                    if (cur.overlook < -10f && cur.zoom >= 15f) {
                        savedDrivingStatus[0] = cur
                        gpsAtOverviewEnter[0] = mapTarget(latNow, lngNow)
                    }
                }
                view.map.mapTextureView?.controller?.mapStatus?.let { ns ->
                    if (ns.overlooking < -10.0 && ns.level >= 15f) {
                        savedNativeDrivingStatus[0] = NativeMapStatus(ns)
                        gpsAtOverviewEnter[0] = mapTarget(latNow, lngNow)
                    }
                }
            }
            val target = computeOverviewCameraTarget(
                view = view,
                route = routeNow,
                mapSize = mapSize,
                density = context.resources.displayMetrics.density,
            )
            if (target == null) {
                NavTrace.log("CAM", "enter overview skipped: insufficient route points (${routeNow.size})")
                return@LaunchedEffect
            }
            val ctrl = view.map.mapTextureView?.controller
            val startNative = ctrl?.mapStatus?.let { NativeMapStatus(it) }
            if (ctrl != null && startNative != null) {
                NavTrace.log(
                    "CAM",
                    "enter overview native glide z=${startNative.level}->${target.zoom} " +
                        "yOff=${startNative.yOffset}->0",
                )
                glideNativeCamera(
                    ctrl = ctrl,
                    start = startNative,
                    endX = target.centerPtX,
                    endY = target.centerPtY,
                    endZoom = target.zoom,
                    endOverlook = 0.0,
                    endRotate = 0f,
                    endXOffset = 0f,
                    endYOffset = 0f,
                    endXScreenOffset = 0f,
                    endYScreenOffset = 0f,
                    entering3D = false,
                    reducedMotion = reducedMotionNow,
                    glidingFlag = overviewGliding,
                    shouldContinue = { navActiveNow && fullViewNow },
                )
            } else {
                // Public-API fallback when native MapController is unavailable.
                val density = context.resources.displayMetrics.density
                val marginX = minOf((36 * density).toInt(), mapSize.width / 4)
                val marginY = minOf((150 * density).toInt(), mapSize.height / 4)
                val fitW = (mapSize.width - marginX * 2).coerceAtLeast(1)
                val fitH = (mapSize.height - marginY * 2).coerceAtLeast(1)
                runCatching {
                    val pts = routeNow.map { LatLng(it.lat, it.lng) }.filter {
                        it.latitude.isFinite() && it.longitude.isFinite() &&
                            it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
                    }
                    if (pts.size >= 2) {
                        val bounds = LatLngBounds.Builder().apply { pts.forEach { include(it) } }.build()
                        view.map.setMapStatus(MapStatusUpdateFactory.newLatLngBounds(bounds, fitW, fitH))
                    }
                }
            }
        } else {
            val wasFullView = prevNavFullView[0]
            prevNavFullView[0] = false
            if (wasFullView) {
                val view = mapHolder[0]
                if (view != null) {
                    val curGps = mapTarget(latNow, lngNow)
                    val enterGps = gpsAtOverviewEnter[0]
                    val ctrl = view.map.mapTextureView?.controller
                    val startNative = ctrl?.mapStatus?.let { NativeMapStatus(it) }
                    val savedNative = savedNativeDrivingStatus[0]
                    if (ctrl != null && startNative != null && savedNative != null) {
                        var endX = savedNative.centerPtX
                        var endY = savedNative.centerPtY
                        if (curGps != null && enterGps != null) {
                            runCatching {
                                val mcCur = com.baidu.mapapi.model.CoordUtil.ll2mc(curGps)
                                val mcEnter = com.baidu.mapapi.model.CoordUtil.ll2mc(enterGps)
                                endX += (mcCur.longitudeE6 - mcEnter.longitudeE6)
                                endY += (mcCur.latitudeE6 - mcEnter.latitudeE6)
                            }
                        }
                        val targetZoom = NavCameraConfig.resolveReturnZoom(
                            mode = navCameraHeightNow,
                            savedZoom = savedNative.level,
                        )
                        NavTrace.log(
                            "CAM",
                            "exit overview native glide z=${startNative.level}->$targetZoom " +
                                "(saved=${savedNative.level} mode=$navCameraHeightNow) " +
                                "yOff=${startNative.yOffset}->${savedNative.yOffset}",
                        )
                        glideNativeCamera(
                            ctrl = ctrl,
                            start = startNative,
                            endX = endX,
                            endY = endY,
                            endZoom = targetZoom,
                            endOverlook = savedNative.overlooking,
                            endRotate = savedNative.rotation,
                            endXOffset = savedNative.xOffset,
                            endYOffset = savedNative.yOffset,
                            endXScreenOffset = savedNative.xScreenOffset,
                            endYScreenOffset = savedNative.yScreenOffset,
                            entering3D = true,
                            reducedMotion = reducedMotionNow,
                            glidingFlag = overviewGliding,
                            shouldContinue = { navActiveNow && !fullViewNow },
                        )
                        if (!navActiveNow || fullViewNow) return@LaunchedEffect
                    } else if (!reducedMotionNow) {
                        // Public-API fallback when native MapController snapshot is unavailable.
                        val start = view.map.mapStatus
                        val startTarget = start?.target
                        val saved = savedDrivingStatus[0]
                        val endTarget = if (saved?.target != null) {
                            if (curGps != null && enterGps != null) {
                                LatLng(
                                    (saved.target.latitude + (curGps.latitude - enterGps.latitude))
                                        .coerceIn(-85.0, 85.0),
                                    (saved.target.longitude + (curGps.longitude - enterGps.longitude))
                                        .coerceIn(-180.0, 180.0),
                                )
                            } else {
                                saved.target
                            }
                        } else {
                            curGps ?: startTarget
                        }
                        if (start != null && startTarget != null && endTarget != null) {
                            val z0 = start.zoom
                            val z1 = NavCameraConfig.resolveReturnZoom(
                                mode = navCameraHeightNow,
                                savedZoom = saved?.zoom,
                                fallbackZoom = 19.5f,
                            )
                            val overlook0 = start.overlook
                            val overlook1 = saved?.overlook ?: -45f
                            val r0 = start.rotate
                            val r1 = saved?.rotate ?: 0f
                            val deltaRot = (((r1 - r0 + 540f) % 360f) + 360f) % 360f - 180f
                            val useExpCoupling = abs(z1 - z0) >= 0.05f
                            val scale0 = 2.0.pow(-z0.toDouble())
                            val scale1 = 2.0.pow(-z1.toDouble())
                            val scaleDenom = scale0 - scale1
                            val anim = Animatable(0f)
                            overviewGliding[0] = true
                            try {
                                anim.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = NAV_OVERVIEW_ANIM_MS,
                                        easing = NavOverviewEasing,
                                    ),
                                ) {
                                    if (!navActiveNow || fullViewNow) return@animateTo
                                    val t = value.coerceIn(0f, 1f)
                                    val z = z0 + (z1 - z0) * t
                                    val centerWeight = if (useExpCoupling && abs(scaleDenom) > 1e-12) {
                                        ((2.0.pow(-z.toDouble()) - scale1) / scaleDenom).coerceIn(0.0, 1.0)
                                    } else {
                                        (1.0 - t.toDouble()).coerceIn(0.0, 1.0)
                                    }
                                    val lat = endTarget.latitude + centerWeight * (startTarget.latitude - endTarget.latitude)
                                    val lng = endTarget.longitude + centerWeight * (startTarget.longitude - endTarget.longitude)
                                    val pitchT = ((t - 0.15f) / 0.85f).coerceIn(0f, 1f)
                                    val pitchEase = pitchT * pitchT * (3f - 2f * pitchT)
                                    val builder = MapStatus.Builder()
                                        .target(LatLng(lat, lng))
                                        .zoom(z)
                                        .overlook(overlook0 + (overlook1 - overlook0) * pitchEase)
                                        .rotate(r0 + deltaRot * t)
                                    runCatching {
                                        view.map.setMapStatus(MapStatusUpdateFactory.newMapStatus(builder.build()))
                                    }
                                }
                            } finally {
                                overviewGliding[0] = false
                            }
                            if (!navActiveNow || fullViewNow) return@LaunchedEffect
                        }
                    }
                }
                fullViewFlag[0] = false
                setNavBrowseUnlocked(false)
                currentOnFinishExitFullView()
            } else if (navBrowseUnlocked[0]) {
                fullViewFlag[0] = false
                setNavBrowseUnlocked(false)
                MapSceneController.setNavBrowseStatus(false)
            }
        }
    }

    // User-initiated or 6 s idle recenter during navigation after panning/pinching away from
    // car-follow. Glides smoothly back to the configured/pristine 3D driving pose (restoring
    // zoom so stationary pinches never linger and pollute future overview exits) before handing
    // car-lock cleanly back to Baidu's SDK.
    LaunchedEffect(navRecenterKey, autoNavRecenterTick) {
        if ((navRecenterKey == 0 && autoNavRecenterTick == 0) || !navActiveNow || fullViewNow) {
            return@LaunchedEffect
        }
        val gen = ++dragGen[0]
        selfPan[0] = false
        setNavBrowseUnlocked(false)
        val fixedZoom = NavCameraConfig.fixedZoomFor(navCameraHeightNow)
        val view = mapHolder[0]
        var targetZoom = fixedZoom
        if (view != null) {
            val ctrl = view.map.mapTextureView?.controller
            val startNative = ctrl?.mapStatus?.let { NativeMapStatus(it) }
            val savedNative = savedNativeDrivingStatus[0]
            if (ctrl != null && startNative != null && savedNative != null) {
                var endX = savedNative.centerPtX
                var endY = savedNative.centerPtY
                val curGps = mapTarget(latNow, lngNow)
                val unlockGps = gpsAtBrowseUnlock[0]
                if (curGps != null && unlockGps != null) {
                    runCatching {
                        val mcCur = com.baidu.mapapi.model.CoordUtil.ll2mc(curGps)
                        val mcUnlock = com.baidu.mapapi.model.CoordUtil.ll2mc(unlockGps)
                        endX += (mcCur.longitudeE6 - mcUnlock.longitudeE6)
                        endY += (mcCur.latitudeE6 - mcUnlock.latitudeE6)
                    }
                }
                val endZoom = NavCameraConfig.resolveReturnZoom(
                    mode = navCameraHeightNow,
                    savedZoom = savedNative.level,
                )
                targetZoom = endZoom
                glideNativeCamera(
                    ctrl = ctrl,
                    start = startNative,
                    endX = endX,
                    endY = endY,
                    endZoom = endZoom,
                    endOverlook = savedNative.overlooking,
                    endRotate = savedNative.rotation,
                    endXOffset = savedNative.xOffset,
                    endYOffset = savedNative.yOffset,
                    endXScreenOffset = savedNative.xScreenOffset,
                    endYScreenOffset = savedNative.yScreenOffset,
                    entering3D = true,
                    reducedMotion = reducedMotionNow,
                    glidingFlag = overviewGliding,
                    durationMs = 340,
                    shouldContinue = { gen == dragGen[0] && navActiveNow && !fullViewNow },
                )
                if (gen != dragGen[0] || !navActiveNow || fullViewNow) return@LaunchedEffect
            }
        }
        MapSceneController.setNavBrowseStatus(false)
        MapSceneController.applyNaviCameraHeight(fixedZoom)
        NavTrace.log(
            "CAM",
            "nav recenter key=$navRecenterKey auto=$autoNavRecenterTick targetZoom=$targetZoom " +
                "mode=$navCameraHeightNow (browseStatus=false)",
        )
    }

    // Live traffic layer for the expanded browse map only; always off on the home corner map,
    // preview map, and delegated to Baidu's engine while navigation is active.
    // Guarded by lastTrafficApplied so expanding/collapsing with traffic disabled does not
    // issue redundant native setTrafficEnabled(false) JNI calls on Frame 0.
    LaunchedEffect(trafficEnabled, detail, navActive, preview, firstFrame) {
        if (navActive) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val showTraffic = trafficEnabled && detail && !preview
        if (lastTrafficApplied[0] == showTraffic) return@LaunchedEffect
        if (runCatching { view.map.setTrafficEnabled(showTraffic) }.isSuccess) {
            lastTrafficApplied[0] = showTraffic
        }
    }

    // User-initiated re-center: resets to the default driving zoom & car center.
    LaunchedEffect(recenterKey) {
        if (recenterKey == 0) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val target = mapTarget(latitude, longitude) ?: return@LaunchedEffect
        val defaultZoom = if (detail) detailZoom else HOME_MAP_ZOOM
        val update = if (recenterZoomReset) {
            MapStatusUpdateFactory.newLatLngZoom(target, defaultZoom)
        } else {
            MapStatusUpdateFactory.newLatLng(target)
        }
        view.map.animateMapStatus(update, MAP_RECENTER_ANIM_MS)
        NavTrace.log("CAM", "recenter key=$recenterKey zoomReset=$recenterZoomReset")
    }

    // Keep the TextureMapView's own base-map palette synced with global dark mode and
    // navigation night anti-glare. Avoid injecting a redundant day theme write when entering
    // daytime navigation (darkMap already false) right between manager.onCreate() and onStart(),
    // while still re-asserting dark mode on nav entry so the shared engine stays dark.
    LaunchedEffect(darkMap, firstFrame, navActive) {
        val view = mapHolder[0] ?: return@LaunchedEffect
        val themeChanged = lastAppliedDarkMap[0] != darkMap
        val shouldApply = themeChanged || (navActive && darkMap)
        if (shouldApply && MapSceneController.applyMapTheme(view, darkMap)) {
            lastAppliedDarkMap[0] = darkMap
            if (themeChanged) {
                invalidateSnapshot(view)
                if (firstFrame && !detailNow && !navActiveNow && !previewNow) {
                    scheduleSnapshot(view, 220)
                }
            }
        }
    }

    // Navigation hands the shared native map engine back in the navi scene (3D/tilted,
    // navi palette, route highlighted). Re-assert the cruise map's own look after every
    // navigation session so the home and expanded map return to the flat 2D style —
    // even when ending navigation in a garage/tunnel without a live GPS fix.
    LaunchedEffect(resetKey) {
        if (resetKey == 0) return@LaunchedEffect
        // A new guide can start before this reset effect runs. Never let the old
        // session's reset pull the map back to the home camera over the new guide.
        if (navActiveNow) {
            NavTrace.log("MAP", "reset skipped: nav active")
            return@LaunchedEffect
        }
        val view = mapHolder[0] ?: return@LaunchedEffect
        val target = mapTarget(latitude, longitude) ?: view.map.mapStatus?.target
        lastFollowed[0] = null
        runCatching {
            view.onResume()
            MapSceneController.restoreTextureMapController(view, dark = darkMapNow)
            view.map.setMapType(BaiduMap.MAP_TYPE_NORMAL)
            // setMapType(MAP_TYPE_NORMAL) internally resets MapController theme to 1 (day);
            // always re-apply dark/day theme immediately after it.
            if (MapSceneController.applyMapTheme(view, darkMapNow)) {
                lastAppliedDarkMap[0] = darkMapNow
            }
            view.map.setBuildingsEnabled(false)
            // The navi scene has its own POI/traffic toggles; MapType alone does not
            // restore the browse map's base POIs.
            view.map.showMapPoi(true)
            val showTraffic = trafficEnabledNow && detailNow && !previewNow
            view.map.setTrafficEnabled(showTraffic)
            lastTrafficApplied[0] = showTraffic
            val zoom = if (detail) detailZoom else HOME_MAP_ZOOM
            val builder = MapStatus.Builder()
                .zoom(zoom)
                .overlook(0f)
                .rotate(0f)
            if (target != null) builder.target(target)
            val applied = view.map.setMapStatus(MapStatusUpdateFactory.newMapStatus(builder.build()))
            NavTrace.log("MAP", "reset after nav applied=$applied zoom=$zoom target=$target")
            if (target != null) initialCameraSet = true
        }.onFailure {
            NavTrace.log("MAP", "reset failed ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    AndroidView(
        modifier = modifier
            .graphicsLayer { alpha = mapAlpha }
            .onSizeChanged { mapSize = it },
        // The AndroidView node is the guard FrameLayout, so destroy the map view we
        // actually created (a leaked TextureMapView keeps the native map context alive).
        onRelease = {
            createdView[0]?.let { mapView -> destroyMapOnce(mapView) }
            createdView[0] = null
            mapHolder[0] = null
        },
        factory = { ctx ->
            // TextureMapView is final, so wrap it: a parent's dispatchTouchEvent runs
            // before the map's own gesture detector, which is the only place early enough
            // to re-enable a flag the navi engine turned off.
            val gestureLogAt = longArrayOf(0L)
            // After a user drag or pinch during guidance, hand camera lock cleanly back to
            // the navi engine so it restores its 3D lane-level zoom and bottom-center car
            // offset. Do NOT write animateMapStatus(newLatLngZoom) here — that wipes Baidu's
            // car yOffset and fights the native recenter.
            fun scheduleNaviRecenter() {
                if (fullViewFlag[0]) return
                val gen = ++dragGen[0]
                mainHandler.postDelayed({
                    if (gen != dragGen[0] || !navNow[0] || fullViewFlag[0]) return@postDelayed
                    autoNavRecenterTick += 1
                }, NAV_DRAG_RECENTER_MS)
            }
            // Unlock C++ car-lock for user pan/pinch while verifying real native browse status
            // so a background SDK re-lock can never leave `navBrowseUnlocked` out of sync.
            fun ensureNavBrowseUnlocked(mapView: TextureMapView) {
                currentOnNavUserGesture()
                val nativeBrowse = MapSceneController.isNavBrowseStatus()
                if (!navBrowseUnlocked[0]) {
                    captureDrivingCamera(mapView)
                    gpsAtBrowseUnlock[0] = mapTarget(latNow, lngNow)
                    setNavBrowseUnlocked(true)
                }
                if (nativeBrowse != true) {
                    MapSceneController.setNavBrowseStatus(true)
                }
            }
            val guard = object : FrameLayout(ctx) {
                override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                    val mapView = mapHolder[0]
                    if (mapView != null) {
                        when (ev.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                dragGen[0]++
                                if (navNow[0] && !fullViewFlag[0]) {
                                    currentOnNavUserGesture()
                                }
                                activePointerId[0] = ev.getPointerId(0)
                                multiTouchActive[0] = false
                                dragX[0] = ev.x
                                dragY[0] = ev.y
                                selfPan[0] = false
                                downTarget[0] = mapView.map.mapStatus?.target
                                val settings = mapView.map.uiSettings
                                val wasEnabled = settings.isScrollGesturesEnabled
                                if (!wasEnabled && gesturesOn[0]) {
                                    settings.isScrollGesturesEnabled = true
                                    settings.isZoomGesturesEnabled = true
                                    settings.isRotateGesturesEnabled = true
                                }
                                val now = System.currentTimeMillis()
                                if (now - gestureLogAt[0] > 2_000) {
                                    gestureLogAt[0] = now
                                    val ctrlNavi = runCatching {
                                        mapView.map.mapTextureView?.controller?.isNaviMode
                                    }.getOrNull()
                                    NavTrace.log(
                                        "GESTURE",
                                        "down scrollWas=$wasEnabled forced=${gesturesOn[0]} " +
                                            "now=${settings.isScrollGesturesEnabled} " +
                                            "nav=${navNow[0]} fullView=${fullViewFlag[0]} ctrlNavi=$ctrlNavi",
                                    )
                                }
                            }
                            MotionEvent.ACTION_POINTER_DOWN -> {
                                // Multi-touch (pinch-zoom / rotate): stop manual pan and unlock
                                // C++ car-lock immediately so the guidance engine does not fight
                                // the user's zoom or change scale mid-gesture.
                                dragGen[0]++
                                multiTouchActive[0] = true
                                selfPan[0] = false
                                if (navNow[0]) {
                                    ensureNavBrowseUnlocked(mapView)
                                }
                            }
                            MotionEvent.ACTION_POINTER_UP -> {
                                val liftedIndex = ev.actionIndex
                                val liftedId = ev.getPointerId(liftedIndex)
                                if (liftedId == activePointerId[0]) {
                                    val nextIndex = if (liftedIndex == 0) 1 else 0
                                    if (nextIndex < ev.pointerCount) {
                                        activePointerId[0] = ev.getPointerId(nextIndex)
                                        dragX[0] = ev.getX(nextIndex)
                                        dragY[0] = ev.getY(nextIndex)
                                    }
                                }
                                selfPan[0] = false
                            }
                            MotionEvent.ACTION_MOVE -> if (ev.pointerCount == 1 && !multiTouchActive[0] && navNow[0]) {
                                val ptrIdx = ev.findPointerIndex(activePointerId[0])
                                if (ptrIdx >= 0) {
                                    val curX = ev.getX(ptrIdx)
                                    val curY = ev.getY(ptrIdx)
                                    val dx = curX - dragX[0]
                                    val dy = curY - dragY[0]
                                    if (!selfPan[0] && kotlin.math.hypot(dx, dy) > PAN_SLOP_PX) {
                                        ensureNavBrowseUnlocked(mapView)
                                        // Let TextureMapView process this move first, then check
                                        // whether the native engine actually moved the camera.
                                        val before = mapView.map.mapStatus?.target
                                        val handled = super.dispatchTouchEvent(ev)
                                        val after = mapView.map.mapStatus?.target
                                        val engineMoved = before != null && after != null &&
                                            (kotlin.math.abs(after.latitude - before.latitude) > 1e-6 ||
                                                kotlin.math.abs(after.longitude - before.longitude) > 1e-6)
                                        if (!engineMoved) {
                                            selfPan[0] = true
                                            // Reset anchor at handoff so PAN_SLOP_PX does not cause a jump.
                                            dragX[0] = curX
                                            dragY[0] = curY
                                            NavTrace.log("GESTURE", "engine ignored pan after browse unlock, taking over")
                                        }
                                        return handled
                                    } else if (selfPan[0] && (dx != 0f || dy != 0f)) {
                                        runCatching {
                                            val projection = mapView.map.projection
                                            val w = mapView.width
                                            val h = mapView.height
                                            if (projection != null && w > 0 && h > 0) {
                                                // Project the finger delta in the lower-middle ground band
                                                // (y >= 55% of height) instead of screen center: on a 3D
                                                // tilted map, center/upper-screen projection is foreshortened
                                                // and moves far faster than the finger.
                                                val refX = curX.coerceIn(w * 0.15f, w * 0.85f)
                                                val refY = curY.coerceIn(h * 0.55f, h * 0.85f)
                                                val pPrev = projection.fromScreenLocation(
                                                    Point((refX - dx).roundToInt(), (refY - dy).roundToInt()),
                                                )
                                                val pCur = projection.fromScreenLocation(
                                                    Point(refX.roundToInt(), refY.roundToInt()),
                                                )
                                                if (pPrev != null && pCur != null) {
                                                    val dLat = pPrev.latitude - pCur.latitude
                                                    val dLng = pPrev.longitude - pCur.longitude
                                                    if (dLat.isFinite() && dLng.isFinite() &&
                                                        kotlin.math.abs(dLat) < MAX_PAN_STEP_DEG &&
                                                        kotlin.math.abs(dLng) < MAX_PAN_STEP_DEG
                                                    ) {
                                                        // Update the native MapController MapStatus directly so
                                                        // Baidu's driving yOffset / yScreenOffset (bottom-center
                                                        // car position) is preserved. Public BaiduMap.setMapStatus(
                                                        // newLatLng) drops yOffset to 0 and teleports the car to
                                                        // screen center on the very first drag frame.
                                                        val ctrl = mapView.map.mapTextureView?.controller
                                                        val nativeStatus = ctrl?.mapStatus
                                                        if (ctrl != null && nativeStatus != null) {
                                                            val mcPrev = com.baidu.mapapi.model.CoordUtil.ll2mc(pPrev)
                                                            val mcCur = com.baidu.mapapi.model.CoordUtil.ll2mc(pCur)
                                                            nativeStatus.centerPtX += (mcPrev.longitudeE6 - mcCur.longitudeE6)
                                                            nativeStatus.centerPtY += (mcPrev.latitudeE6 - mcCur.latitudeE6)
                                                            ctrl.setMapStatus(nativeStatus, false)
                                                        } else {
                                                            val curTarget = mapView.map.mapStatus?.target
                                                            if (curTarget != null) {
                                                                mapView.map.setMapStatus(
                                                                    MapStatusUpdateFactory.newLatLng(
                                                                        LatLng(
                                                                            curTarget.latitude + dLat,
                                                                            curTarget.longitude + dLng,
                                                                        ),
                                                                    ),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            dragX[0] = curX
                                            dragY[0] = curY
                                        }
                                        // Consume while selfPan owns the drag so native scroll never double-pans.
                                        return true
                                    }
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                if ((selfPan[0] || navBrowseUnlocked[0] || multiTouchActive[0]) &&
                                    navNow[0] && !fullViewFlag[0]
                                ) {
                                    scheduleNaviRecenter()
                                }
                                selfPan[0] = false
                                multiTouchActive[0] = false
                                activePointerId[0] = MotionEvent.INVALID_POINTER_ID
                            }
                        }
                    }
                    return super.dispatchTouchEvent(ev)
                }
            }
            val view = TextureMapView(ctx)
            NavTrace.log("MAPVIEW", "create id=${System.identityHashCode(view)}")
            createdView[0] = view
            guard.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            view.apply {
                val mapView = this
                onCreate(ctx, null)
                map.setOnMapLoadedCallback {
                    NavTrace.log("MAPVIEW", "loaded id=${System.identityHashCode(view)}")
                }
                // A re-created map starts at the SDK default centre (Beijing); park it on
                // the car immediately instead of waiting for the reveal effects.
                mapTarget(latitude, longitude)?.let { target ->
                    runCatching {
                        map.setMapStatus(
                            MapStatusUpdateFactory.newLatLngZoom(
                                target,
                                if (detail) detailZoom else HOME_MAP_ZOOM,
                            ),
                        )
                    }
                }
                showZoomControls(false)
                showScaleControl(false)
                setLogoPosition(LogoPosition.logoPostionCenterBottom)
                map.apply {
                    setMapType(BaiduMap.MAP_TYPE_NORMAL)
                    if (MapSceneController.applyMapTheme(mapView, darkMapNow)) {
                        lastAppliedDarkMap[0] = darkMapNow
                    }
                    val initialTraffic = trafficEnabledNow && detailNow && !previewNow
                    setTrafficEnabled(initialTraffic)
                    lastTrafficApplied[0] = initialTraffic
                    setBuildingsEnabled(false)
                    uiSettings.isCompassEnabled = false
                    uiSettings.isOverlookingGesturesEnabled = false
                    setInteractive(uiSettings, interactive)
                    // Second line of defence: also re-assert on the map's own gesture
                    // callback (runs later, but covers the case where the flag is flipped
                    // between dispatch and detection).
                    setOnMapTouchListener { event ->
                        if (event.actionMasked == MotionEvent.ACTION_DOWN && gesturesOn[0]) {
                            uiSettings.isScrollGesturesEnabled = true
                            uiSettings.isZoomGesturesEnabled = true
                            uiSettings.isRotateGesturesEnabled = true
                        }
                    }
                    setOnFirstFrameDrawListener {
                        if (firstFrameSeen.compareAndSet(false, true)) {
                            post {
                                firstFrameNow.set(true)
                                firstFrame = true
                                if (MapSceneController.applyMapTheme(mapView, darkMapNow)) {
                                    lastAppliedDarkMap[0] = darkMapNow
                                }
                                scheduleSnapshot(mapView, 250)
                            }
                        }
                    }
                    setOnMapStatusChangeListener(object : BaiduMap.OnMapStatusChangeListener {
                        override fun onMapStatusChangeStart(status: MapStatus) {
                            cameraMoving.set(true)
                            invalidateSnapshot(mapView)
                        }

                        override fun onMapStatusChangeStart(status: MapStatus, reason: Int) {
                            cameraMoving.set(true)
                            invalidateSnapshot(mapView)
                        }

                        override fun onMapStatusChange(status: MapStatus) {
                            captureDrivingCamera(mapView)
                        }
                        override fun onMapStatusChangeFinish(status: MapStatus) {
                            cameraMoving.set(false)
                            captureDrivingCamera(mapView)
                            if (!detailNow && !navActiveNow && !previewNow) {
                                scheduleSnapshot(mapView, HOME_SNAPSHOT_DELAY_MS)
                            }
                        }
                    })
                }
                mapHolder[0] = this
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) onResume()
            }
            guard
        },
        update = { _ ->
            val view = mapHolder[0] ?: return@AndroidView
            gesturesOn[0] = interactive
            navNow[0] = navActive
            fullViewFlag[0] = navFullView
            if (lastInteractiveApplied[0] != interactive) {
                lastInteractiveApplied[0] = interactive
                setInteractive(view.map.uiSettings, interactive)
            }
            hasPositionNow.set(hasPosition)

            // During active guidance the native engine draws the live traffic-colored route;
            // skip mapping/filtering hundreds-to-thousands of route points on every HUD toggle.
            val poly = routeHolder[0]
            val endMarker = endMarkerHolder[0]
            if (navActive) {
                if (poly != null) {
                    poly.remove()
                    routeHolder[0] = null
                }
                if (endMarker != null) {
                    endMarker.remove()
                    endMarkerHolder[0] = null
                }
                lastRouteRendered[0] = null
            } else if (lastRouteRendered[0] !== route || ((poly == null || endMarker == null) && route.size >= 2)) {
                lastRouteRendered[0] = route
                // Route plan points are already bd09; do NOT re-convert via mapTarget.
                val routePts = route.map { LatLng(it.lat, it.lng) }.filter {
                    it.latitude.isFinite() && it.longitude.isFinite() &&
                        it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
                }
                if (routePts.size >= 2) {
                    if (poly == null) {
                        routeHolder[0] = view.map.addOverlay(
                            PolylineOptions()
                                .points(routePts)
                                .width(routeWidth)
                                .color(colors.mint.toArgb()),
                        ) as? Polyline
                    } else {
                        poly.points = routePts
                    }
                    val endPt = routePts.last()
                    if (endMarker == null) {
                        endMarkerHolder[0] = view.map.addOverlay(
                            MarkerOptions()
                                .position(endPt)
                                .icon(endMarkerIcon)
                                .anchor(0.5f, 0.5f)
                                .zIndex(11)
                                .flat(true),
                        ) as? Marker
                    } else {
                        endMarker.position = endPt
                    }
                } else {
                    if (poly != null) {
                        poly.remove()
                        routeHolder[0] = null
                    }
                    if (endMarker != null) {
                        endMarker.remove()
                        endMarkerHolder[0] = null
                    }
                }
            }

            val target = mapTarget(latitude, longitude)
            val marker = markerHolder[0]
            if (!hasPosition || target == null) {
                // A stale car marker is worse than no marker: remove it as soon as the
                // position is no longer usable instead of leaving it on the map.
                marker?.remove()
                markerHolder[0] = null
                lastMarkerTarget[0] = null
                return@AndroidView
            }
            if (marker == null) {
                markerHolder[0] = view.map.addOverlay(
                    MarkerOptions()
                        .position(target)
                        .icon(markerIcon)
                        .anchor(0.5f, 0.5f)
                        .zIndex(10)
                        .flat(true),
                ) as? Marker
                lastMarkerTarget[0] = target
            } else if (lastMarkerTarget[0] != target) {
                marker.position = target
                lastMarkerTarget[0] = target
            }
        },
    )
}

private data class OverviewCameraTarget(
    val centerPtX: Double,
    val centerPtY: Double,
    val zoom: Float,
)

private fun computeOverviewCameraTarget(
    view: TextureMapView,
    route: List<NavPoint>,
    mapSize: IntSize,
    density: Float,
): OverviewCameraTarget? {
    if (mapSize.width <= 0 || mapSize.height <= 0 || route.size < 2) return null
    val pts = route.map { LatLng(it.lat, it.lng) }.filter {
        it.latitude.isFinite() && it.longitude.isFinite() &&
            it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
    }
    if (pts.size < 2) return null
    return runCatching {
        val bounds = LatLngBounds.Builder().apply { pts.forEach { include(it) } }.build()
        val sw = com.baidu.mapapi.model.CoordUtil.ll2mc(bounds.southwest) ?: return null
        val ne = com.baidu.mapapi.model.CoordUtil.ll2mc(bounds.northeast) ?: return null
        if (abs(ne.longitudeE6 - sw.longitudeE6) < 1.0 && abs(ne.latitudeE6 - sw.latitudeE6) < 1.0) {
            return null
        }
        val marginX = minOf((36 * density).toInt(), mapSize.width / 4)
        val marginY = minOf((150 * density).toInt(), mapSize.height / 4)
        val fitW = (mapSize.width - marginX * 2).coerceAtLeast(1)
        val fitH = (mapSize.height - marginY * 2).coerceAtLeast(1)
        val rawZoom = view.map.getZoomToBound(
            sw.longitudeE6.toInt(),
            ne.latitudeE6.toInt(),
            ne.longitudeE6.toInt(),
            sw.latitudeE6.toInt(),
            fitW,
            fitH,
        )
        if (!rawZoom.isFinite() || rawZoom < 3f || rawZoom > 21f) return null
        OverviewCameraTarget(
            centerPtX = (sw.longitudeE6 + ne.longitudeE6) / 2.0,
            centerPtY = (sw.latitudeE6 + ne.latitudeE6) / 2.0,
            zoom = rawZoom.coerceIn(3f, 20.5f),
        )
    }.getOrNull()
}

private suspend fun glideNativeCamera(
    ctrl: com.baidu.platform.comapi.map.MapController,
    start: NativeMapStatus,
    endX: Double,
    endY: Double,
    endZoom: Float,
    endOverlook: Double,
    endRotate: Float,
    endXOffset: Float,
    endYOffset: Float,
    endXScreenOffset: Float,
    endYScreenOffset: Float,
    entering3D: Boolean,
    reducedMotion: Boolean,
    glidingFlag: BooleanArray,
    durationMs: Int = NAV_OVERVIEW_ANIM_MS,
    shouldContinue: () -> Boolean,
) {
    if (reducedMotion) {
        val finalFrame = NativeMapStatus(start).apply {
            centerPtX = endX
            centerPtY = endY
            level = endZoom
            overlooking = endOverlook
            rotation = endRotate
            xOffset = endXOffset
            yOffset = endYOffset
            xScreenOffset = endXScreenOffset
            yScreenOffset = endYScreenOffset
            hasAnimation = 0
            animationTime = 0
        }
        runCatching { ctrl.setMapStatus(finalFrame, false) }
        return
    }
    val startX = start.centerPtX
    val startY = start.centerPtY
    val z0 = start.level
    val z1 = endZoom
    val overlook0 = start.overlooking
    val r0 = start.rotation
    val deltaRot = (((endRotate - r0 + 540f) % 360f) + 360f) % 360f - 180f
    val xOff0 = start.xOffset
    val yOff0 = start.yOffset
    val xScr0 = start.xScreenOffset
    val yScr0 = start.yScreenOffset
    val useExpCoupling = abs(z1 - z0) >= 0.05f
    val scale0 = 2.0.pow(-z0.toDouble())
    val scale1 = 2.0.pow(-z1.toDouble())
    val scaleDenom = scale0 - scale1
    val anim = Animatable(0f)
    glidingFlag[0] = true
    try {
        anim.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = durationMs,
                easing = NavOverviewEasing,
            ),
        ) {
            if (!shouldContinue()) return@animateTo
            val t = value.coerceIn(0f, 1f)
            val z = z0 + (z1 - z0) * t
            val centerWeight = if (useExpCoupling && abs(scaleDenom) > 1e-12) {
                ((2.0.pow(-z.toDouble()) - scale1) / scaleDenom).coerceIn(0.0, 1.0)
            } else {
                (1.0 - t.toDouble()).coerceIn(0.0, 1.0)
            }
            // Mirror symmetry: flatten early when lifting out of 3D, pitch late when diving into 3D.
            val pitchT = if (entering3D) {
                ((t - 0.15f) / 0.85f).coerceIn(0f, 1f)
            } else {
                (t / 0.85f).coerceIn(0f, 1f)
            }
            val pitchEase = pitchT * pitchT * (3f - 2f * pitchT)
            val frame = NativeMapStatus(start).apply {
                centerPtX = endX + centerWeight * (startX - endX)
                centerPtY = endY + centerWeight * (startY - endY)
                level = z
                overlooking = overlook0 + (endOverlook - overlook0) * pitchEase
                rotation = r0 + deltaRot * t
                xOffset = xOff0 + (endXOffset - xOff0) * pitchEase
                yOffset = yOff0 + (endYOffset - yOff0) * pitchEase
                xScreenOffset = xScr0 + (endXScreenOffset - xScr0) * pitchEase
                yScreenOffset = yScr0 + (endYScreenOffset - yScr0) * pitchEase
                hasAnimation = 0
                animationTime = 0
            }
            runCatching { ctrl.setMapStatus(frame, false) }
        }
    } finally {
        glidingFlag[0] = false
    }
}

private fun setInteractive(settings: UiSettings, interactive: Boolean) {
    settings.isScrollGesturesEnabled = interactive
    settings.isZoomGesturesEnabled = interactive
    settings.isRotateGesturesEnabled = interactive
    settings.setDoubleClickZoomEnabled(interactive)
    settings.setTwoTouchClickZoomEnabled(interactive)
    settings.isOverlookingGesturesEnabled = false
}

private fun mapTarget(latitude: Double, longitude: Double): LatLng? {
    if (latitude == 0.0 && longitude == 0.0) return null
    val (bdLat, bdLng) = CoordUtil.wgs84ToBd09(latitude, longitude)
    if (!bdLat.isFinite() || !bdLng.isFinite()) return null
    return LatLng(bdLat, bdLng)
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
 * Destination cap marker paired visually with [locationDot]: matching 36 dp footprint, soft halo,
 * crisp white outer ring, solid accent core, and a clean white center dot so route previews
 * terminate symmetrically with the start dot.
 */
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
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val hasValidLimit = limit != null && limit > 0
    Box(modifier.fillMaxSize()) {
        // Top toolbar and traffic light share one vertical Column so they can never collide
        // horizontally on narrow 360dp screens or multi-direction junctions.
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
            )
        }

        // Bottom-left readout. It doubles as "close the map", so it must never render an
        // empty shell: with no live speed and no known limit the whole card is omitted
        // and the top-left collapse button remains the way back.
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

        // The legend describes the decorative fallback map; the live SDK map has no
        // route/camera/sign overlays, so keeping it would be misleading.
        if (!BaiduMapSdk.available) {
            MapLegend(
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = SlmSpace.screenH, bottom = 18.dp),
            )
        } else {
            // Bottom-right utility stack: lightweight traffic toggle above one-tap recenter.
            // Lives opposite the speed card and never appears on the home corner map.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = SlmSpace.screenH, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TrafficToggleButton(
                    enabled = trafficEnabled,
                    onClick = onToggleTraffic,
                )
                LocateButton(onClick = onRecenter)
            }
        }
    }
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