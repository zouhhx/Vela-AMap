package com.zouhu.speedlimit.ui.screen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.CameraPosition
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.Marker
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.Polyline
import com.amap.api.maps.model.PolylineOptions
import com.zouhu.speedlimit.data.map.amap.AmapSdk
import com.zouhu.speedlimit.data.map.baidu.BaiduMappers
import com.zouhu.speedlimit.data.map.baidu.CoordUtil
import com.zouhu.speedlimit.data.nav.AmapNavSource
import com.zouhu.speedlimit.data.nav.NavCameraConfig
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.log2
import kotlin.math.roundToInt

// Keep on-screen content scale identical between home mini-map (scale 0.38) and expanded map.
private const val HOME_MAP_ZOOM = 18f
private const val MAP_ZOOM_ANIM_MS = 580L
private const val MAP_RECENTER_ANIM_MS = 450L
private const val HOME_SNAPSHOT_DELAY_MS = 80L
private const val PREVIEW_IDLE_ZOOM = 13f
private const val NAV_DRAG_RECENTER_MS = 6_000L
private const val NAV_DRIVING_TILT_DEG = 45f
private const val NAV_AUTO_DEFAULT_ZOOM = 18.2f
private const val NAV_CAMERA_ANIM_MS = 320L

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
    follow: Boolean = false,
    accuracyM: Float = 0f,
    route: List<NavPoint> = emptyList(),
    fitRoute: Boolean = false,
    preview: Boolean = false,
    resetKey: Int = 0,
    navActive: Boolean = false,
    navFullView: Boolean = false,
    navCameraHeight: String = NavCameraConfig.MODE_AUTO,
    navCarPose: AmapNavSource.NavCarPose = AmapNavSource.NavCarPose(),
    cameras: List<CameraInfo> = emptyList(),
    onFinishExitFullView: () -> Unit = {},
    onNavUserGesture: () -> Unit = {},
    darkMap: Boolean = LocalSlmDarkTheme.current,
    trafficEnabled: Boolean = false,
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
    var mapVisible by remember { mutableStateOf(false) }
    val revealAlpha by animateFloatAsState(
        targetValue = if (mapVisible) 1f else 0f,
        animationSpec = tween(280),
        label = "mapRevealAlpha",
    )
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
                navCarPose = navCarPose,
                cameras = cameras,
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
    navCarPose: AmapNavSource.NavCarPose = AmapNavSource.NavCarPose(),
    cameras: List<CameraInfo> = emptyList(),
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
    val currentOnSnapshot by rememberUpdatedState(onSnapshot)
    val currentOnSnapshotInvalidate by rememberUpdatedState(onSnapshotInvalidate)
    val currentOnRevealed by rememberUpdatedState(onRevealed)
    val currentOnFinishExitFullView by rememberUpdatedState(onFinishExitFullView)
    val currentOnNavUserGesture by rememberUpdatedState(onNavUserGesture)
    val currentOnNavBrowseChanged by rememberUpdatedState(onNavBrowseChanged)
    val fullViewNow by rememberUpdatedState(navFullView)
    val navActiveNow by rememberUpdatedState(navActive)
    val detailNow by rememberUpdatedState(detail)
    val previewNow by rememberUpdatedState(preview)
    val darkMapNow by rememberUpdatedState(darkMap)
    val trafficEnabledNow by rememberUpdatedState(trafficEnabled)

    val markerIcon = remember(colors.mint) {
        BitmapDescriptorFactory.fromBitmap(locationDot(context, colors.mint.toArgb()))
    }
    val endMarkerIcon = remember(colors.red) {
        BitmapDescriptorFactory.fromBitmap(destinationDot(context, colors.red.toArgb()))
    }
    val mapHolder = remember { arrayOfNulls<TextureMapView>(1) }
    val markerHolder = remember { arrayOfNulls<Marker>(1) }
    val endMarkerHolder = remember { arrayOfNulls<Marker>(1) }
    val cameraMarkers = remember { mutableListOf<Marker>() }
    val routeHolder = remember { arrayOfNulls<Polyline>(1) }
    val lastFollowed = remember { arrayOfNulls<LatLng>(1) }
    val routeWidth = remember { (6f * context.resources.displayMetrics.density).coerceAtLeast(5f) }
    val pendingSnapshot = remember { arrayOfNulls<Runnable>(1) }
    val snapshotGeneration = remember { AtomicInteger(0) }
    val firstFrameSeen = remember { AtomicBoolean(false) }
    val firstFrameNow = remember { AtomicBoolean(false) }
    val hasPositionNow = remember { AtomicBoolean(false) }
    val cameraMoving = remember { AtomicBoolean(false) }
    val navDetachedFlag = remember { booleanArrayOf(false) }
    val dragGen = remember { intArrayOf(0) }
    val lastInteractiveApplied = remember { arrayOfNulls<Boolean>(1) }
    val lastTrafficApplied = remember { arrayOfNulls<Boolean>(1) }
    val lastAppliedMapType = remember { arrayOfNulls<Int>(1) }
    val lastMarkerTarget = remember { arrayOfNulls<LatLng>(1) }
    val lastRouteRendered = remember { arrayOfNulls<List<NavPoint>>(1) }
    val lastCameraSignature = remember { arrayOf("") }
    var autoNavRecenterTick by remember { mutableIntStateOf(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val active = remember { booleanArrayOf(true) }
    var firstFrame by remember { mutableStateOf(false) }
    var revealStarted by remember { mutableStateOf(false) }
    var initialCameraSet by remember { mutableStateOf(false) }
    var zoomTransitionInitialized by remember { mutableStateOf(false) }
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
        NavCameraConfig.fixedZoomFor(navCameraHeight) ?: NAV_AUTO_DEFAULT_ZOOM

    fun destroyMapOnce(view: TextureMapView) {
        if (mapDestroyed.compareAndSet(false, true)) {
            NavTrace.log("AMAP_VIEW", "destroy id=${System.identityHashCode(view)}")
            runCatching {
                markerHolder[0]?.remove()
                markerHolder[0] = null
                lastMarkerTarget[0] = null
                endMarkerHolder[0]?.remove()
                endMarkerHolder[0] = null
                cameraMarkers.forEach { it.remove() }
                cameraMarkers.clear()
                routeHolder[0]?.remove()
                routeHolder[0] = null
                view.onPause()
                view.onDestroy()
            }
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
                if (active[0] &&
                    !detailNow &&
                    !navActiveNow &&
                    !previewNow &&
                    !cameraMoving.get() &&
                    firstFrameNow.get() &&
                    (hasPositionNow.get() || revealStarted)
                ) {
                    runCatching {
                        view.map?.getMapScreenShot(object : AMap.OnMapScreenShotListener {
                            override fun onMapScreenShot(bitmap: Bitmap?) {
                                if (bitmap != null) deliverSnapshot(bitmap, generation)
                            }

                            override fun onMapScreenShot(bitmap: Bitmap?, status: Int) {
                                if (bitmap != null) deliverSnapshot(bitmap, generation)
                            }
                        })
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
                Lifecycle.Event.ON_START -> runCatching { view.onResume() }
                Lifecycle.Event.ON_STOP -> runCatching { view.onPause() }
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

    LaunchedEffect(firstFrame, hasPosition, edgeReady) {
        if (firstFrame && hasPosition && edgeReady && !revealStarted) {
            revealStarted = true
            currentOnRevealed()
            mapHolder[0]?.let { scheduleSnapshot(it, 220) }
        }
    }

    LaunchedEffect(firstFrame, hasPosition) {
        if (firstFrame && hasPosition && !revealStarted) {
            delay(1_800)
            if (!revealStarted) {
                revealStarted = true
                currentOnRevealed()
                mapHolder[0]?.let { scheduleSnapshot(it, 260) }
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(2_500)
        firstFrameNow.set(true)
        firstFrame = true
    }

    // First fix: park camera immediately at home/detail zoom.
    LaunchedEffect(hasPosition, detail, navActive) {
        if (!hasPosition || initialCameraSet || fitRoute || preview || navActive) return@LaunchedEffect
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        val target = mapTargetGcj02(latitude, longitude) ?: return@LaunchedEffect
        aMap.moveCamera(
            CameraUpdateFactory.newLatLngZoom(
                target,
                if (detail) detailZoom else HOME_MAP_ZOOM,
            ),
        )
        initialCameraSet = true
    }

    // Smooth expand/collapse zoom sync for the persistent home <-> detail map.
    LaunchedEffect(detail, detailZoom) {
        if (!zoomTransitionInitialized) {
            zoomTransitionInitialized = true
            return@LaunchedEffect
        }
        if (!fitRoute && !preview && !navActive) {
            if (!initialCameraSet) return@LaunchedEffect
            val view = mapHolder[0] ?: return@LaunchedEffect
            val aMap = view.map ?: return@LaunchedEffect
            invalidateSnapshot(view)
            if (detail) {
                aMap.animateCamera(CameraUpdateFactory.zoomTo(detailZoom), MAP_ZOOM_ANIM_MS, null)
            } else {
                val target = mapTargetGcj02(latitude, longitude)
                val update = if (target != null) {
                    CameraUpdateFactory.newCameraPosition(CameraPosition(target, HOME_MAP_ZOOM, 0f, 0f))
                } else {
                    CameraUpdateFactory.zoomTo(HOME_MAP_ZOOM)
                }
                aMap.animateCamera(update, MAP_ZOOM_ANIM_MS, null)
                scheduleSnapshot(view, MAP_ZOOM_ANIM_MS + HOME_SNAPSHOT_DELAY_MS)
            }
        }
    }

    // Continuous browse/home position follow with accuracy deadband.
    LaunchedEffect(hasPosition, follow, latitude, longitude, fitRoute, preview, navActive) {
        if (!hasPosition || !follow || fitRoute || preview || navActive) return@LaunchedEffect
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        val target = mapTargetGcj02(latitude, longitude) ?: return@LaunchedEffect
        val last = lastFollowed[0]
        if (last != null) {
            val moved = BaiduMappers.haversine(last.latitude, last.longitude, target.latitude, target.longitude)
            val deadband = maxOf(20.0, accuracyM.toDouble() * 0.8)
            if (moved < deadband) return@LaunchedEffect
        }
        lastFollowed[0] = target
        aMap.animateCamera(CameraUpdateFactory.newLatLng(target), MAP_RECENTER_ANIM_MS, null)
    }

    // Search route preview fit.
    LaunchedEffect(route, fitRoute, preview, mapSize, firstFrame) {
        if (!firstFrame || mapSize.width == 0 || mapSize.height == 0) return@LaunchedEffect
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        val pts = route.map { LatLng(it.lat, it.lng) }.filter {
            it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
        }
        if (!fitRoute || pts.size < 2) {
            if (preview) {
                val target = mapTargetGcj02(latitude, longitude)
                if (target != null) {
                    runCatching {
                        aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(target, PREVIEW_IDLE_ZOOM))
                    }
                }
            }
            return@LaunchedEffect
        }
        delay(60)
        runCatching {
            val bounds = LatLngBounds.Builder().apply { pts.forEach { include(it) } }.build()
            val pad = (32 * context.resources.displayMetrics.density).toInt()
            aMap.animateCamera(
                CameraUpdateFactory.newLatLngBoundsRect(bounds, pad, pad, pad, pad),
                320L,
                null,
            )
        }
    }

    // Headless AMap navigation 3D driving camera follow & overview switcher.
    LaunchedEffect(navActive, navFullView, navCarPose, navCameraHeight, navRecenterKey, autoNavRecenterTick, mapSize) {
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        if (!navActive) {
            setNavDetached(false)
            return@LaunchedEffect
        }
        if (navFullView) {
            setNavDetached(false)
            if (mapSize.width > 0 && mapSize.height > 0) {
                aMap.setPointToCenter(mapSize.width / 2, mapSize.height / 2)
            }
            val pts = route.map { LatLng(it.lat, it.lng) }.filter {
                it.latitude.isFinite() && it.longitude.isFinite()
            }
            if (pts.size >= 2) {
                runCatching {
                    val bounds = LatLngBounds.Builder().apply { pts.forEach { include(it) } }.build()
                    val padX = (36 * context.resources.displayMetrics.density).toInt()
                    val padTop = (160 * context.resources.displayMetrics.density).toInt()
                    val padBottom = (120 * context.resources.displayMetrics.density).toInt()
                    aMap.animateCamera(
                        CameraUpdateFactory.newLatLngBoundsRect(bounds, padX, padX, padTop, padBottom),
                        400L,
                        null,
                    )
                }
            }
            return@LaunchedEffect
        }

        // Recenter triggered explicitly or by 6s idle timer.
        if (navRecenterKey > 0 || autoNavRecenterTick > 0) {
            setNavDetached(false)
        }
        if (navDetachedFlag[0]) return@LaunchedEffect

        if (mapSize.width > 0 && mapSize.height > 0) {
            // Place the car in the lower-third driving band cleanly via AMap's public API.
            aMap.setPointToCenter(mapSize.width / 2, (mapSize.height * 0.72f).toInt())
        }
        val target = if (navCarPose.valid) {
            LatLng(navCarPose.lat, navCarPose.lng)
        } else {
            mapTargetGcj02(latitude, longitude)
        } ?: return@LaunchedEffect
        val bearing = if (navCarPose.valid) navCarPose.bearing else 0f
        val camPos = CameraPosition(target, resolveNavZoom(), NAV_DRIVING_TILT_DEG, bearing)
        runCatching {
            aMap.animateCamera(CameraUpdateFactory.newCameraPosition(camPos), NAV_CAMERA_ANIM_MS, null)
        }
        currentOnFinishExitFullView()
    }

    // Live traffic layer: expanded browse map (persisted toggle) or active navigation.
    LaunchedEffect(trafficEnabled, detail, navActive, preview, firstFrame) {
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        val showTraffic = navActive || (trafficEnabled && detail && !preview)
        if (lastTrafficApplied[0] == showTraffic) return@LaunchedEffect
        if (runCatching { aMap.isTrafficEnabled = showTraffic }.isSuccess) {
            lastTrafficApplied[0] = showTraffic
        }
    }

    // User-initiated browse recenter.
    LaunchedEffect(recenterKey) {
        if (recenterKey == 0) return@LaunchedEffect
        val aMap = mapHolder[0]?.map ?: return@LaunchedEffect
        val target = mapTargetGcj02(latitude, longitude) ?: return@LaunchedEffect
        val defaultZoom = if (detail) detailZoom else HOME_MAP_ZOOM
        val update = if (recenterZoomReset) {
            CameraUpdateFactory.newCameraPosition(CameraPosition(target, defaultZoom, 0f, 0f))
        } else {
            CameraUpdateFactory.newLatLng(target)
        }
        aMap.animateCamera(update, MAP_RECENTER_ANIM_MS, null)
    }

    // Sync day/night and browse/navi base-map style via official AMap map types.
    LaunchedEffect(darkMap, navActive, firstFrame) {
        val view = mapHolder[0] ?: return@LaunchedEffect
        val aMap = view.map ?: return@LaunchedEffect
        val desiredType = when {
            navActive && darkMap -> AMap.MAP_TYPE_NAVI_NIGHT
            navActive -> AMap.MAP_TYPE_NAVI
            darkMap -> AMap.MAP_TYPE_NIGHT
            else -> AMap.MAP_TYPE_NORMAL
        }
        if (lastAppliedMapType[0] != desiredType) {
            runCatching {
                aMap.mapType = desiredType
                lastAppliedMapType[0] = desiredType
            }
            invalidateSnapshot(view)
            if (firstFrame && !detailNow && !navActiveNow && !previewNow) {
                scheduleSnapshot(view, 220)
            }
        }
    }

    // Restore flat 2D browse camera cleanly when navigation ends.
    LaunchedEffect(resetKey) {
        if (resetKey == 0 || navActiveNow) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val aMap = view.map ?: return@LaunchedEffect
        lastFollowed[0] = null
        setNavDetached(false)
        runCatching {
            if (mapSize.width > 0 && mapSize.height > 0) {
                aMap.setPointToCenter(mapSize.width / 2, mapSize.height / 2)
            }
            val desiredType = if (darkMapNow) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
            aMap.mapType = desiredType
            lastAppliedMapType[0] = desiredType
            val showTraffic = trafficEnabledNow && detailNow && !previewNow
            aMap.isTrafficEnabled = showTraffic
            lastTrafficApplied[0] = showTraffic
            val target = mapTargetGcj02(latitude, longitude) ?: aMap.cameraPosition?.target
            val zoom = if (detail) detailZoom else HOME_MAP_ZOOM
            if (target != null) {
                aMap.animateCamera(
                    CameraUpdateFactory.newCameraPosition(CameraPosition(target, zoom, 0f, 0f)),
                    360L,
                    null,
                )
            }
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
            val view = TextureMapView(ctx)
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
            view.onResume()
            view.map?.apply {
                val initialType = if (darkMapNow) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
                mapType = initialType
                lastAppliedMapType[0] = initialType
                val initialTraffic = trafficEnabledNow && detailNow && !previewNow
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
                mapTargetGcj02(latitude, longitude)?.let { target ->
                    moveCamera(
                        CameraUpdateFactory.newLatLngZoom(
                            target,
                            if (detail) detailZoom else HOME_MAP_ZOOM,
                        ),
                    )
                }
                setOnMapLoadedListener {
                    if (firstFrameSeen.compareAndSet(false, true)) {
                        firstFrameNow.set(true)
                        firstFrame = true
                        scheduleSnapshot(view, 250)
                    }
                    NavTrace.log("AMAP_VIEW", "loaded id=${System.identityHashCode(view)}")
                }
                setOnCameraChangeListener(object : AMap.OnCameraChangeListener {
                    override fun onCameraChange(position: CameraPosition?) {
                        cameraMoving.set(true)
                        invalidateSnapshot(view)
                    }

                    override fun onCameraChangeFinish(position: CameraPosition?) {
                        cameraMoving.set(false)
                        if (firstFrameNow.get() && !detailNow && !navActiveNow && !previewNow) {
                            scheduleSnapshot(view, HOME_SNAPSHOT_DELAY_MS)
                        }
                    }
                })
                setOnMapTouchListener { ev ->
                    if (!navActiveNow || fullViewNow) return@setOnMapTouchListener
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN -> {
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
            }
            hasPositionNow.set(hasPosition)

            // Route polyline & red destination dot (both preview and headless active navigation).
            val poly = routeHolder[0]
            val endMarker = endMarkerHolder[0]
            if (lastRouteRendered[0] !== route || ((poly == null || endMarker == null) && route.size >= 2)) {
                lastRouteRendered[0] = route
                val routePts = route.map { LatLng(it.lat, it.lng) }.filter {
                    it.latitude.isFinite() && it.longitude.isFinite() &&
                        it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
                }
                if (routePts.size >= 2) {
                    if (poly == null) {
                        routeHolder[0] = aMap.addPolyline(
                            PolylineOptions()
                                .addAll(routePts)
                                .width(routeWidth)
                                .color(colors.mint.toArgb())
                                .zIndex(5f),
                        )
                    } else {
                        poly.points = routePts
                    }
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
                    endMarker?.remove()
                    endMarkerHolder[0] = null
                }
            }

            // Minimal speed-camera markers on expanded map when coordinates are available.
            val visibleCameras = if (detail && !preview) {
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
                    val icon = BitmapDescriptorFactory.fromBitmap(
                        cameraPinBitmap(context, cam.speedLimit, colors.red.toArgb()),
                    )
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

            // Car position marker (prefers AMapNavi road-snapped pose during active navigation).
            val target = if (navActive && navCarPose.valid) {
                LatLng(navCarPose.lat, navCarPose.lng)
            } else {
                mapTargetGcj02(latitude, longitude)
            }
            val marker = markerHolder[0]
            if ((!hasPosition && !navCarPose.valid) || target == null) {
                marker?.remove()
                markerHolder[0] = null
                lastMarkerTarget[0] = null
                return@AndroidView
            }
            if (marker == null) {
                markerHolder[0] = aMap.addMarker(
                    MarkerOptions()
                        .position(target)
                        .icon(markerIcon)
                        .anchor(0.5f, 0.5f)
                        .zIndex(10f)
                        .setFlat(true),
                )
                lastMarkerTarget[0] = target
            } else if (lastMarkerTarget[0] != target) {
                marker.position = target
                lastMarkerTarget[0] = target
            }
        },
    )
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

        if (!AmapSdk.available) {
            MapLegend(
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = SlmSpace.screenH, bottom = 18.dp),
            )
        } else {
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
