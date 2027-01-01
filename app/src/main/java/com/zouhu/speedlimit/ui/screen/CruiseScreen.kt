package com.zouhu.speedlimit.ui.screen

import android.app.Activity
import android.content.Intent
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationEndReason
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zouhu.speedlimit.domain.engine.NavAlertResolver
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.domain.model.TrafficLightInfo
import com.zouhu.speedlimit.ui.CruiseUiState
import com.zouhu.speedlimit.ui.CruiseViewModel
import com.zouhu.speedlimit.ui.isCruiseSevereAlertActive
import com.zouhu.speedlimit.ui.component.CameraCapsule
import com.zouhu.speedlimit.ui.component.IntervalAvgCircle
import com.zouhu.speedlimit.ui.component.LaneGuide
import com.zouhu.speedlimit.ui.component.LimitSign
import com.zouhu.speedlimit.ui.component.SevereEdgeGlow
import com.zouhu.speedlimit.ui.component.SpeedGauge
import com.zouhu.speedlimit.ui.component.rememberSeverePulseAlpha
import com.zouhu.speedlimit.ui.component.speedGaugeAngleDeg
import com.zouhu.speedlimit.data.map.amap.AmapMapStyle
import com.zouhu.speedlimit.data.nav.AmapNavSource
import com.zouhu.speedlimit.data.nav.NavMapOverlayState
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.data.tts.TtsPlayer
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.domain.model.CameraInfo
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.domain.model.NavUiState
import com.zouhu.speedlimit.ui.nav.NavHud
import com.zouhu.speedlimit.ui.nav.NavSearchScreen
import com.zouhu.speedlimit.ui.nav.NavStartGate
import com.zouhu.speedlimit.ui.nav.NavStartWindowEffect
import com.zouhu.speedlimit.ui.component.TrafficLightCapsule
import android.net.Uri
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.SpeedLimitMeterTheme
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun CruiseScreen(viewModel: CruiseViewModel, locationGranted: Boolean = true) {
    val context = LocalContext.current
    var mapExpanded by rememberSaveable { mutableStateOf(false) }
    var mapSettled by remember { mutableStateOf(mapExpanded) }
    var homeSettled by remember { mutableStateOf(!mapExpanded) }
    var showSearch by remember { mutableStateOf(false) }
    val startGate = remember { NavStartGate() }
    var pendingStart by remember { mutableStateOf(0) }

    fun cancelPendingStart() {
        startGate.cancel()
        pendingStart = 0
    }
    // Bumped by the full-screen 归中 button to return the camera to the car at default driving zoom.
    var recenterKey by remember { mutableStateOf(0) }
    // Conditional navigation recenter state: shown only after manual pan/pinch away from car-follow.
    var navDetached by remember { mutableStateOf(false) }
    var navRecenterKey by remember { mutableStateOf(0) }
    val mapProgress = remember { Animatable(if (mapExpanded) 1f else 0f) }

    // Navigation lives inside the expanded map page (no separate nav screen).
    val navSource = remember { AmapNavSource() }
    // Voice lives at the screen's app scope, but its trigger is inside BaiduNavSource:
    // nav callbacks keep arriving while the Activity is stopped or the screen is locked.
    val appContext = LocalContext.current.applicationContext
    val settingsRepo = remember(appContext) { AppGraph.settingsRepository(appContext) }
    val tts = remember(appContext) {
        TtsPlayer(
            context = appContext,
            apiKeyProvider = { settingsRepo.currentMimoKey() },
            voiceProvider = { settingsRepo.currentMimoVoice() },
        )
    }
    LaunchedEffect(navSource) {
        navSource.attachVoice(tts) { viewModel.state.value.ttsEnabled }
    }
    LaunchedEffect(navSource, context) {
        (context as? Activity)?.let { navSource.bindHost(it) }
    }
    DisposableEffect(navSource) {
        onDispose {
            navSource.detachVoice()
            tts.release()
        }
    }
    val initialShellSettings = remember(viewModel) { CruiseShellSettings.from(viewModel.state.value) }
    val shellSettingsFlow = remember(viewModel) {
        viewModel.state
            .map { CruiseShellSettings.from(it) }
            .distinctUntilChanged()
    }
    val shellSettings by shellSettingsFlow.collectAsStateWithLifecycle(initialValue = initialShellSettings)
    val navActive by navSource.active.collectAsStateWithLifecycle()
    val initialShellNav = remember(navSource) { CruiseShellNavState.from(navSource.state.value) }
    val shellNavFlow = remember(navSource) {
        navSource.state
            .map { CruiseShellNavState.from(it) }
            .distinctUntilChanged()
    }
    val shellNav by shellNavFlow.collectAsStateWithLifecycle(initialValue = initialShellNav)
    val navCarPose by navSource.carPose.collectAsStateWithLifecycle()
    val navMapOverlay by navSource.mapOverlay.collectAsStateWithLifecycle()
    val navInterval by navSource.navInterval.collectAsStateWithLifecycle()
    val sceneRevision by navSource.sceneRevision.collectAsStateWithLifecycle()
    val sdkNightMode by navSource.sdkNightMode.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    var currentHour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    val resolvedTheme = ThemePolicy.resolve(
        mode = shellSettings.appearanceMode,
        systemDark = systemDark,
        navActive = navActive,
        hourOfDay = currentHour,
        sdkNightMode = sdkNightMode,
    )
    // Refresh the wall-clock hour periodically while auto night anti-glare can trigger
    // (entering nav or crossing 18:00 / 06:00 while driving).
    LaunchedEffect(navActive, resolvedTheme.naviAutoMode) {
        currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (!navActive || !resolvedTheme.naviAutoMode) return@LaunchedEffect
        while (true) {
            delay(60_000L)
            currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        }
    }

    fun collapseMap() {
        cancelPendingStart()
        if (showSearch) {
            navSource.clearPreviewRoute()
            showSearch = false
        }
        mapExpanded = false
    }

    NavStartWindowEffect(
        pendingStart = pendingStart,
        live = mapExpanded,
        showSearch = showSearch,
        consume = startGate::consume,
        onCancel = { cancelPendingStart() },
        onStart = {
            pendingStart = 0
            // Let the preview screen's TextureMapView finish onPause/onDestroy before
            // creating and starting the guide view. G0 only tested one map + guideView.
            NavTrace.log("NAV", "search closed; starting guide after preview map disposal")
            if (!navSource.startGuide()) {
                showSearch = true
            }
        },
    )

    BackHandler(enabled = mapExpanded || navActive) {
        when {
            navActive -> navSource.stop()
            else -> collapseMap()
        }
    }
    LaunchedEffect(navActive) {
        viewModel.setNavActive(navActive)
    }
    // Keep Baidu Navi day/night mode and night anti-glare synced with global appearance
    // mode, system theme, and SDK auto callbacks (including during active navigation).
    LaunchedEffect(resolvedTheme.appDark, resolvedTheme.navDark, resolvedTheme.naviAutoMode) {
        navSource.setThemeState(
            appDark = resolvedTheme.appDark,
            navDark = resolvedTheme.navDark,
            naviAutoMode = resolvedTheme.naviAutoMode,
        )
    }
    LaunchedEffect(shellSettings.ttsEnabled, shellSettings.navVoiceSource, shellSettings.baiduVoiceMode) {
        navSource.setVoiceSettings(
            enabled = shellSettings.ttsEnabled,
            source = shellSettings.navVoiceSource,
            baiduMode = shellSettings.baiduVoiceMode,
        )
    }
    LaunchedEffect(shellSettings.navCameraHeight) {
        navSource.setCameraHeightMode(shellSettings.navCameraHeight)
    }
    // Keep status/navigation bar icon contrast aligned when night anti-glare darkens
    // the navigation map over a light global app theme. Keyed on statusBarDark so
    // unrelated recompositions do not spam WindowInsetsController IPC.
    val statusBarDark = if (mapExpanded) resolvedTheme.mapDark else resolvedTheme.appDark
    LaunchedEffect(statusBarDark) {
        (context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !statusBarDark
                isAppearanceLightNavigationBars = !statusBarDark
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            cancelPendingStart()
            navSource.release()
            viewModel.setNavActive(false)
        }
    }

    val reducedMotion = rememberReducedMotion()
    val mapHitInteraction = remember { MutableInteractionSource() }
    val mapHitPressed by mapHitInteraction.collectIsPressedAsState()
    val mapPressScaleState = animateFloatAsState(
        targetValue = if (mapHitPressed && !mapExpanded && !reducedMotion) 0.985f else 1f,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.PressSpring),
        label = "cornerMapPressScale",
    )

    LaunchedEffect(mapExpanded, reducedMotion) {
        val expanding = mapExpanded
        if (expanding) {
            homeSettled = false
        } else {
            // Immediately disable map drag gestures while collapsing.
            mapSettled = false
        }
        val result = mapProgress.animateTo(
            targetValue = if (expanding) 1f else 0f,
            animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.MapTransitionSpring),
        )
        if (result.endReason == AnimationEndReason.Finished) {
            if (expanding) {
                mapSettled = true
            } else {
                homeSettled = true
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(LocalSlmColors.current.bg)) {
        val landscape = maxWidth > maxHeight

        val onFinishExitFullView = remember(navSource) { { navSource.finishExitFullViewHandover() } }
        val onNavUserGesture = remember(navSource) { { navSource.onUserNavGestureStarted() } }
        val onNavBrowseChanged = remember { { detached: Boolean -> navDetached = detached } }

        // One continuous 1:1 map layer: stays at unified zoom and glides via pure GPU translation
        // + zero-offscreen feathered curtains between corner mini-map and full-screen map.
        MapTransitionLayer(
            viewModel = viewModel,
            progress = mapProgress,
            pressScaleState = mapPressScaleState,
            showStatic = mapSettled,
            loadStatic = mapExpanded,
            homeSettled = homeSettled,
            landscape = landscape,
            route = shellNav.route,
            fitRoute = false,
            resetKey = sceneRevision,
            navActive = navActive,
            navFullView = navActive && shellNav.fullView,
            navCameraHeight = shellSettings.navCameraHeight,
            navCarPose = navCarPose,
            navMapOverlay = navMapOverlay,
            onFinishExitFullView = onFinishExitFullView,
            onNavUserGesture = onNavUserGesture,
            darkMap = resolvedTheme.mapDark,
            mapStyle = shellSettings.mapStyle,
            trafficEnabled = shellSettings.mapTrafficEnabled,
            paused = showSearch || pendingStart != 0,
            recenterKey = recenterKey,
            recenterZoomReset = true,
            navRecenterKey = navRecenterKey,
            onNavBrowseChanged = onNavBrowseChanged,
            modifier = Modifier.fillMaxSize(),
        )

        val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.MapFadeInSpec)
        val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.MapFadeOutSpec)
        val enterScale = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.MapTransitionSpring)
        val exitScale = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.MapFadeOutSpec)

        // Keep CruiseLayer mounted off-layout while expanded (mirroring MapChromeHost) so
        // collapsing back to cruise home never pays Frame-0 cold composition/layout of SpeedGauge.
        val cruiseAlphaState = animateFloatAsState(
            targetValue = if (!mapExpanded) 1f else 0f,
            animationSpec = if (!mapExpanded) enterFade else exitFade,
            label = "cruiseLayerAlpha",
        )
        val cruiseScaleState = animateFloatAsState(
            targetValue = if (!mapExpanded) 1f else 0.98f,
            animationSpec = if (!mapExpanded) enterScale else exitScale,
            label = "cruiseLayerScale",
        )
        val cruiseVisible by remember {
            derivedStateOf {
                isCruiseLayerVisible(
                    mapExpanded = mapExpanded,
                    cruiseAlpha = cruiseAlphaState.value,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    if (!cruiseVisible) {
                        layout(0, 0) {}
                    } else {
                        layout(placeable.width, placeable.height) {
                            placeable.place(0, 0)
                        }
                    }
                }
                .then(if (!cruiseVisible) Modifier.clearAndSetSemantics {} else Modifier)
                .graphicsLayer {
                    alpha = cruiseAlphaState.value
                    val s = cruiseScaleState.value
                    scaleX = s
                    scaleY = s
                },
        ) {
            CruiseLayer(
                viewModel = viewModel,
                visible = cruiseVisible,
                landscape = landscape,
                mapHitInteraction = mapHitInteraction,
                onOpenMap = { mapExpanded = true },
            )
        }

        // Pre-warm MapChrome once the home screen settles after cold start so the very first
        // corner-map expansion does not pay cold composition, vector XML decode, or font shaping
        // on Frame 0. When hidden it is unplaced (0x0 bounds) and semantically cleared: zero
        // touch interception, zero overdraw, and zero Flow collection on the home screen.
        var chromePrewarmed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(MAP_CHROME_PREWARM_DELAY_MS)
            chromePrewarmed = true
        }
        val chromeAlphaState = animateFloatAsState(
            targetValue = if (mapExpanded) 1f else 0f,
            animationSpec = if (mapExpanded) enterFade else exitFade,
            label = "mapChromeAlpha",
        )
        val chromeVisible by remember {
            derivedStateOf {
                isMapChromeVisible(
                    mapExpanded = mapExpanded || navActive,
                    chromeAlpha = chromeAlphaState.value,
                )
            }
        }
        if (shouldMountMapChrome(chromeVisible = chromeVisible, prewarmed = chromePrewarmed)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        if (!chromeVisible) {
                            layout(0, 0) {}
                        } else {
                            layout(placeable.width, placeable.height) {
                                placeable.place(0, 0)
                            }
                        }
                    }
                    .then(if (!chromeVisible) Modifier.clearAndSetSemantics {} else Modifier)
                    .graphicsLayer {
                        alpha = chromeAlphaState.value
                    },
            ) {
                MapChromeHost(
                    viewModel = viewModel,
                    live = mapExpanded,
                    visible = chromeVisible,
                    settled = mapSettled,
                    showSearch = showSearch,
                    startingNav = pendingStart != 0,
                    onClose = { collapseMap() },
                    onOpenSettings = {
                        runCatching {
                            context.startActivity(Intent(context, SettingsActivity::class.java))
                        }
                    },
                    onOpenSearch = {
                        cancelPendingStart()
                        showSearch = true
                    },
                    onStartNav = {
                        // A new destination gets a new token; any older delayed start is
                        // invalid even if its 320 ms delay has not expired yet.
                        pendingStart = startGate.request()
                        showSearch = false
                    },
                    onCloseSearch = {
                        cancelPendingStart()
                        navSource.clearPreviewRoute()
                        showSearch = false
                    },
                    onRecenter = {
                        recenterKey += 1
                    },
                    trafficEnabled = shellSettings.mapTrafficEnabled,
                    onToggleTraffic = {
                        viewModel.setMapTrafficEnabled(!shellSettings.mapTrafficEnabled)
                    },
                    mapStyle = shellSettings.mapStyle,
                    onSelectMapStyle = { styleId ->
                        viewModel.setMapStyle(styleId)
                    },
                    navDetached = navDetached,
                    onNavRecenter = {
                        navRecenterKey += 1
                    },
                    navSource = navSource,
                    navInterval = navInterval,
                    navActive = navActive,
                    navDark = resolvedTheme.navDark,
                )
            }
        }

        // Overlay only: with permission granted this never renders, so the verified
        // cruise/map layout is untouched. Denial previously left a silently blank screen.
        LocationPermissionCard(
            visible = !locationGranted && !mapExpanded,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.md),
        )
    }
}

/**
 * Restrained guidance shown only while location permission is denied, with a direct route
 * to the system settings page. Previously a denial produced no feedback at all.
 */
@Composable
private fun LocationPermissionCard(visible: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalSlmColors.current
    val context = LocalContext.current
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(SlmMotion.FadeInSpec) + slideInVertically(SlmMotion.snappySpring()) { it },
        exit = fadeOut(SlmMotion.FadeOutSpec),
    ) {
        Row(
            modifier = Modifier
                .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
                .padding(horizontal = SlmSpace.md, vertical = SlmSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SlmSpace.sm),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "需要位置权限",
                    color = colors.text,
                    style = SlmTypography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "授权后才能显示车速、限速与电子眼",
                    color = colors.muted,
                    style = SlmTypography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .heightIn(min = SlmSpace.touchMin)
                    .clip(SlmShapes.pill)
                    .background(colors.accentDim)
                    .slmPressable(
                        pressedScale = 0.94f,
                        onClickLabel = "打开系统设置",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null),
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                    )
                    .padding(horizontal = SlmSpace.md),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "去设置",
                    color = colors.accent,
                    style = SlmTypography.labelLarge,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MapTransitionLayer(
    viewModel: CruiseViewModel,
    progress: Animatable<Float, AnimationVector1D>,
    pressScaleState: State<Float>,
    showStatic: Boolean,
    loadStatic: Boolean,
    homeSettled: Boolean,
    landscape: Boolean,
    route: List<NavPoint> = emptyList(),
    fitRoute: Boolean = false,
    resetKey: Int = 0,
    navActive: Boolean = false,
    navFullView: Boolean = false,
    navCameraHeight: String = com.zouhu.speedlimit.data.nav.NavCameraConfig.MODE_AUTO,
    navCarPose: AmapNavSource.NavCarPose = AmapNavSource.NavCarPose(),
    navMapOverlay: NavMapOverlayState = NavMapOverlayState(),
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
    val bg = LocalSlmColors.current.bg
    // Pure GPU 1:1 translation + bg-colored SrcOver feather curtains:
    // - Zero CompositingStrategy.Offscreen fullscreen FBO copies per frame.
    // - Zero scale transform on TextureMapView -> identical zoom/LOD/crispness on home & expanded.
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = progress.value.coerceIn(0f, 1f)
                val press = if (p < 0.05f) pressScaleState.value else 1f
                scaleX = press
                scaleY = press
                transformOrigin = if (landscape) TransformOrigin(1f, 0.5f) else TransformOrigin(1f, 0f)
            },
    ) {
        MapLayerHost(
            viewModel = viewModel,
            showStatic = showStatic,
            loadStatic = loadStatic,
            homeSettled = homeSettled,
            landscape = landscape,
            progress = progress,
            route = route,
            fitRoute = fitRoute,
            resetKey = resetKey,
            navActive = navActive,
            navFullView = navFullView,
            navCameraHeight = navCameraHeight,
            navCarPose = navCarPose,
            navMapOverlay = navMapOverlay,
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
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val homeFrac = (1f - progress.value).coerceIn(0f, 1f)
                    if (landscape) {
                        translationX = size.width * 0.25f * homeFrac
                        translationY = 0f
                    } else {
                        translationX = size.width * 0.31f * homeFrac
                        translationY = -size.height * 0.31f * homeFrac
                    }
                },
        )
        if (!showStatic) {
            MapFeatherCurtains(
                progress = progress,
                landscape = landscape,
                bg = bg,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Zero-offscreen feathered reveal curtains painted in [bg] over the bottom-most map layer.
 * Mathematically equivalent to Offscreen + DstOut over solid [bg], while allocating zero
 * fullscreen FBOs and zero Brushes per frame during 60/90/120 Hz transitions.
 */
@Composable
private fun MapFeatherCurtains(
    progress: Animatable<Float, AnimationVector1D>,
    landscape: Boolean,
    bg: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    val sweep = if (landscape) 0.71f else 0.78f
                    translationX = -p * size.width * sweep
                    alpha = (1f - p * p).coerceIn(0f, 1f)
                }
                .drawWithCache {
                    val horizontalVeil = if (landscape) {
                        Brush.horizontalGradient(
                            0f to bg,
                            0.50f to bg,
                            0.565f to bg.copy(alpha = 0.5f),
                            0.71f to Color.Transparent,
                            1f to Color.Transparent,
                        )
                    } else {
                        Brush.horizontalGradient(
                            0f to bg,
                            0.62f to bg,
                            0.669f to bg.copy(alpha = 0.5f),
                            0.78f to Color.Transparent,
                            1f to Color.Transparent,
                        )
                    }
                    onDrawBehind {
                        drawRect(brush = horizontalVeil)
                    }
                },
        )
        if (!landscape) {
            Spacer(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = progress.value.coerceIn(0f, 1f)
                        translationY = p * size.height * 0.704f
                        alpha = (1f - p * p).coerceIn(0f, 1f)
                    }
                    .drawWithCache {
                        val verticalVeil = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.296f to Color.Transparent,
                            0.342f to bg.copy(alpha = 0.5f),
                            0.38f to bg,
                            1f to bg,
                        )
                        onDrawBehind {
                            drawRect(brush = verticalVeil)
                        }
                    },
            )
        }
    }
}

@Composable
private fun CruiseLayer(
    viewModel: CruiseViewModel,
    visible: Boolean,
    landscape: Boolean,
    mapHitInteraction: MutableInteractionSource,
    onOpenMap: () -> Unit,
) {
    val initialState = remember(viewModel, visible) { viewModel.state.value }
    val stateFlow = remember(viewModel, visible) {
        if (!visible) emptyFlow() else viewModel.state
    }
    val state by stateFlow.collectAsStateWithLifecycle(initialValue = initialState)
    val view = LocalView.current
    Box(Modifier.fillMaxSize()) {
        if (landscape) {
            Row(Modifier.fillMaxSize()) {
                CruiseContent(state, true, visible = visible, modifier = Modifier.weight(1f).fillMaxHeight())
                Spacer(Modifier.weight(1f))
            }
        } else {
            CruiseContent(state, false, visible = visible, modifier = Modifier.fillMaxSize())
        }

        // The map region itself is the entry (tap the map to open it), with ripple suppressed
        // so the borderless corner map never flashes a rectangular gray ripple block.
        Box(
            Modifier
                .align(if (landscape) Alignment.CenterEnd else Alignment.TopEnd)
                .then(
                    if (landscape) {
                        Modifier.fillMaxHeight().fillMaxWidth(0.5f)
                    } else {
                        Modifier.statusBarsPadding().fillMaxWidth(0.44f).fillMaxHeight(0.36f)
                    }
                )
                .clickable(
                    interactionSource = mapHitInteraction,
                    indication = null,
                    onClickLabel = "展开地图",
                ) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onOpenMap()
                }
        )

        val severeEdgeActive = visible && state.showSpeed && isCruiseSevereAlertActive(state)
        val severePulseState = rememberSeverePulseAlpha(
            active = severeEdgeActive,
            label = "cruiseSevereEdge",
        )
        SevereEdgeGlow(
            active = severeEdgeActive,
            pulseAlpha = severePulseState,
        )
    }
}

internal data class CruiseShellSettings(
    val appearanceMode: String,
    val mapStyle: String,
    val ttsEnabled: Boolean,
    val navVoiceSource: String,
    val baiduVoiceMode: String,
    val navCameraHeight: String,
    val mapTrafficEnabled: Boolean,
) {
    companion object {
        fun from(state: CruiseUiState): CruiseShellSettings = CruiseShellSettings(
            appearanceMode = state.appearanceMode,
            mapStyle = state.mapStyle,
            ttsEnabled = state.ttsEnabled,
            navVoiceSource = state.navVoiceSource,
            baiduVoiceMode = state.baiduVoiceMode,
            navCameraHeight = state.navCameraHeight,
            mapTrafficEnabled = state.mapTrafficEnabled,
        )
    }
}

internal data class CruiseShellNavState(
    val route: List<NavPoint>,
    val fullView: Boolean,
) {
    companion object {
        fun from(state: NavUiState): CruiseShellNavState = CruiseShellNavState(
            route = state.route,
            fullView = state.fullView,
        )
    }
}

private data class MapTarget(
    val ak: String,
    val latitude: Double,
    val longitude: Double,
    /** Any usable position, coarse or precise: the map may be revealed. */
    val hasPosition: Boolean,
    /** Position good enough to follow continuously (avoids chasing a jittering network fix). */
    val follow: Boolean,
    val accuracyM: Float,
    /** Coarse moving flag for browse camera zero-deadband gating (avoids 1 km/h recompositions). */
    val isMoving: Boolean,
    val cameras: List<CameraInfo>,
)

private data class MapStatus(
    val speedKmh: Int,
    val limit: Int?,
    val over: Boolean,
    val showSpeed: Boolean,
    val trafficLight: TrafficLightInfo?,
)

private const val MAP_CHROME_PREWARM_DELAY_MS = 750L

/**
 * Defer heavy Baidu Navi SDK initialization (disk mkdirs, libapp_BaiduNaviApplib.so load,
 * native BNMapController setup) until the first map-expand spring has settled — unless the
 * user explicitly opens search or navigation earlier.
 */
internal fun shouldTriggerNaviInit(
    mapExpanded: Boolean,
    mapSettled: Boolean,
    showSearch: Boolean,
    navActive: Boolean,
): Boolean = showSearch || navActive || (mapExpanded && mapSettled)

internal fun isMapChromeVisible(mapExpanded: Boolean, chromeAlpha: Float): Boolean =
    mapExpanded || chromeAlpha > 0.001f

internal fun isCruiseLayerVisible(mapExpanded: Boolean, cruiseAlpha: Float): Boolean =
    !mapExpanded || cruiseAlpha > 0.001f

internal fun shouldMountMapChrome(chromeVisible: Boolean, prewarmed: Boolean): Boolean =
    chromeVisible || prewarmed

@Composable
private fun MapLayerHost(
    viewModel: CruiseViewModel,
    showStatic: Boolean,
    loadStatic: Boolean,
    homeSettled: Boolean,
    landscape: Boolean,
    progress: Animatable<Float, AnimationVector1D>,
    route: List<NavPoint> = emptyList(),
    fitRoute: Boolean = false,
    resetKey: Int = 0,
    navActive: Boolean = false,
    navFullView: Boolean = false,
    navCameraHeight: String = com.zouhu.speedlimit.data.nav.NavCameraConfig.MODE_AUTO,
    navCarPose: AmapNavSource.NavCarPose = AmapNavSource.NavCarPose(),
    navMapOverlay: NavMapOverlayState = NavMapOverlayState(),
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
    val initialTarget = remember(viewModel) {
        val s = viewModel.state.value
        MapTarget(
            ak = s.mapAk,
            latitude = s.latitude,
            longitude = s.longitude,
            hasPosition = s.hasPosition,
            follow = s.showCruiseData,
            accuracyM = s.locationAccuracyM,
            isMoving = s.showSpeed && s.speedKmh >= BrowseMapCameraFollower.MOVING_SPEED_THRESHOLD_KMH,
            cameras = s.cameras,
        )
    }
    val targetFlow = remember(viewModel) {
        viewModel.state
            .map { s ->
                MapTarget(
                    ak = s.mapAk,
                    latitude = s.latitude,
                    longitude = s.longitude,
                    hasPosition = s.hasPosition,
                    follow = s.showCruiseData,
                    accuracyM = s.locationAccuracyM,
                    isMoving = s.showSpeed && s.speedKmh >= BrowseMapCameraFollower.MOVING_SPEED_THRESHOLD_KMH,
                    cameras = s.cameras,
                )
            }
            .distinctUntilChanged()
    }
    val target by targetFlow.collectAsStateWithLifecycle(initialValue = initialTarget)
    MapLayer(
        ak = target.ak,
        latitude = target.latitude,
        longitude = target.longitude,
        hasPosition = target.hasPosition,
        follow = target.follow,
        accuracyM = target.accuracyM,
        isMoving = target.isMoving,
        showStatic = showStatic,
        loadStatic = loadStatic,
        homeScale = 1f,
        progress = progress,
        landscape = landscape,
        homeSettled = homeSettled,
        route = route,
        fitRoute = fitRoute,
        resetKey = resetKey,
        navActive = navActive,
        navFullView = navFullView,
        navCameraHeight = navCameraHeight,
        navCarPose = navCarPose,
        navMapOverlay = navMapOverlay,
        cameras = target.cameras,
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
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
private fun MapChromeHost(
    viewModel: CruiseViewModel,
    live: Boolean,
    visible: Boolean,
    settled: Boolean,
    showSearch: Boolean,
    startingNav: Boolean,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onStartNav: () -> Unit,
    onCloseSearch: () -> Unit,
    onRecenter: () -> Unit,
    trafficEnabled: Boolean,
    onToggleTraffic: () -> Unit,
    mapStyle: String,
    onSelectMapStyle: (String) -> Unit,
    navDetached: Boolean,
    onNavRecenter: () -> Unit,
    navSource: AmapNavSource,
    navInterval: com.zouhu.speedlimit.domain.engine.CruiseEnforcementSnapshot,
    navActive: Boolean,
    navDark: Boolean,
) {
    val context = LocalContext.current
    val initialStatus = remember(viewModel, visible) {
        val s = viewModel.state.value
        MapStatus(
            speedKmh = s.speedKmh,
            limit = s.limit,
            over = s.overSpeed == OverSpeedState.OVER || s.overSpeed == OverSpeedState.SEVERE,
            showSpeed = s.showSpeed,
            trafficLight = s.trafficLight,
        )
    }
    val statusFlow = remember(viewModel, visible) {
        if (!visible) {
            emptyFlow()
        } else {
            viewModel.state
                .map { s ->
                    MapStatus(
                        speedKmh = s.speedKmh,
                        limit = s.limit,
                        over = s.overSpeed == OverSpeedState.OVER || s.overSpeed == OverSpeedState.SEVERE,
                        showSpeed = s.showSpeed,
                        trafficLight = s.trafficLight,
                    )
                }
                .distinctUntilChanged()
        }
    }
    val liveStatus by statusFlow.collectAsStateWithLifecycle(initialValue = initialStatus)
    var frozenStatus by remember(viewModel, visible) { mutableStateOf(initialStatus) }
    // Snapshot the latest cruise readout right as the chrome enters, freeze during the
    // expand/collapse animations so text changes cannot trigger mid-animation layout, and
    // resume live updates once settled.
    LaunchedEffect(visible, settled, liveStatus) {
        if (!visible || settled) {
            frozenStatus = liveStatus
        }
    }
    val status = if (settled) liveStatus else frozenStatus
    val triggerNaviInit = shouldTriggerNaviInit(
        mapExpanded = live,
        mapSettled = settled,
        showSearch = showSearch,
        navActive = navActive,
    )
    LaunchedEffect(triggerNaviInit) {
        if (triggerNaviInit) {
            (context as? Activity)?.let { navSource.attach(it) }
        }
    }

    val reducedMotion = rememberReducedMotion()
    val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
    val sheetEnterSlide = SlmMotion.motionOrSnap<IntOffset>(reducedMotion, SlmMotion.interactiveSpring())
    val sheetExitSlide = SlmMotion.motionOrSnap<IntOffset>(reducedMotion, tween(180))
    val showMapChrome = !navActive && !startingNav

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = showMapChrome,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(enterFade),
            exit = fadeOut(exitFade),
        ) {
            MapChrome(
                speedKmh = status.speedKmh,
                over = status.over,
                limit = status.limit,
                trafficLight = if (visible) status.trafficLight else null,
                showSpeed = status.showSpeed,
                trafficEnabled = trafficEnabled,
                onToggleTraffic = onToggleTraffic,
                onClose = onClose,
                onOpenSettings = onOpenSettings,
                onOpenSearch = onOpenSearch,
                onRecenter = onRecenter,
                mapStyle = mapStyle,
                onSelectMapStyle = onSelectMapStyle,
                chromeActive = live && showMapChrome && !showSearch,
                modifier = Modifier.fillMaxSize(),
            )
        }

        AnimatedVisibility(
            visible = navActive,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(enterFade),
            exit = fadeOut(exitFade),
        ) {
            val nav by navSource.state.collectAsStateWithLifecycle()
            val navCruise by viewModel.state.collectAsStateWithLifecycle()
            // AMap AimlessMode cruise and active navigation are mutually exclusive by SDK contract.
            // Feed only navigation-native interval enforcement here (point cameras arrive via
            // `nav.camera`) so no stale pre-navigation cruise snapshot can mask native nav alerts.
            val navAlert = remember(nav, navInterval, navCruise.thresholdPct) {
                NavAlertResolver.resolve(
                    nav = nav,
                    cruise = navInterval,
                    thresholdPct = navCruise.thresholdPct,
                )
            }
            SpeedLimitMeterTheme(darkTheme = navDark) {
                NavHud(
                    nav = nav,
                    alert = navAlert,
                    onExit = { navSource.stop() },
                    onToggleFullView = {
                        if (nav.fullView) {
                            navSource.setFullView(false, deferNativeHandover = !reducedMotion)
                        } else {
                            navSource.setFullView(true)
                        }
                    },
                    navDetached = navDetached,
                    onNavRecenter = onNavRecenter,
                )
            }
        }

        // Bridges the mandatory 320 ms Baidu preview-map disposal window without flashing MapChrome.
        AnimatedVisibility(
            visible = startingNav && !navActive,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(enterFade) + scaleIn(
                SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring),
                initialScale = 0.94f,
            ),
            exit = fadeOut(exitFade),
        ) {
            SpeedLimitMeterTheme(darkTheme = navDark) {
                Box(
                    modifier = Modifier
                        .slmFloatingCard(shape = SlmShapes.pill, strongBorder = true)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "正在进入导航…",
                        color = LocalSlmColors.current.text,
                        style = SlmTypography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // When starting navigation, unmount immediately (ExitTransition.None) so the preview
        // TextureMapView begins onPause/onDestroy at t=0 ms and gets the full 320 ms window.
        AnimatedVisibility(
            visible = showSearch,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(enterFade) + slideInVertically(sheetEnterSlide) { it / 10 },
            exit = if (startingNav) {
                ExitTransition.None
            } else {
                fadeOut(exitFade) + slideOutVertically(sheetExitSlide) { it / 10 }
            },
        ) {
            val searchCruise by viewModel.state.collectAsStateWithLifecycle()
            NavSearchScreen(
                source = navSource,
                cruise = searchCruise,
                onStartNav = onStartNav,
                onBack = onCloseSearch,
            )
        }
    }
}

@Composable
internal fun CruiseContent(
    state: CruiseUiState,
    landscape: Boolean,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    val reducedMotion = rememberReducedMotion()
    // Interval UI is governed by the interval state machine itself, not the nearest
    // point camera type (a regular speed camera inside a section must not hide the avg ring).
    val showAvg = state.interval.phase == IntervalPhase.INSIDE && state.intervalAvgVisible
    val gaugeSize = if (landscape) 180.dp else 296.dp
    val avgSize = if (landscape) 104.dp else 112.dp
    val signSize = gaugeSize * if (landscape) 0.311f else 0.243f
    val verticalPad = if (landscape) 10.dp else 14.dp
    val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
    val avgEnter = fadeIn(enterFade) +
        scaleIn(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring), initialScale = 0.88f)
    val avgExit = fadeOut(exitFade) +
        scaleOut(SlmMotion.motionOrSnap(reducedMotion, tween<Float>(140)), targetScale = 0.90f)

    if (landscape) {
        Column(
            modifier = modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = verticalPad, bottom = verticalPad),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.animateContentSize(
                        SlmMotion.motionOrSnap(reducedMotion, SlmMotion.interactiveSpring()),
                    ),
                ) {
                    GaugeWithSign(state, gaugeSize, signSize, animateInfinite = visible)
                    AnimatedVisibility(
                        visible = showAvg,
                        enter = avgEnter,
                        exit = avgExit,
                    ) {
                        Box(Modifier.padding(start = 26.dp)) {
                            IntervalAvgCircle(
                                state.interval.avgKmh.roundToInt(), state.intervalAvg, state.intervalLimit,
                                diameter = avgSize,
                                animateInfinite = visible,
                            )
                        }
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .animateContentSize(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring())),
            ) {
                LaneGuide(
                    lanes = state.lanes,
                    visible = state.lanes.isNotEmpty(),
                    cellHeight = 42.dp,
                    cellMinWidth = 34.dp,
                )
                CameraCapsule(
                    visible = state.cameraAhead,
                    cameraType = state.cameraType,
                    distText = state.cameraDistText,
                    label = state.cameraLabel,
                    limit = state.cameraLimit,
                    compact = true,
                )
                TrafficLightCapsule(
                    info = state.trafficLight,
                    compact = true,
                    active = visible,
                )
            }
        }
    } else {
        // Portrait: anchor the main SpeedGauge at a fixed screen position independent of bottom
        // capsules so it never shifts upward into the top-right corner mini-map. All secondary
        // indicators stack bottom-up inside the lower region below the fixed gauge and scale
        // smoothly by space abundance with explicit readability floors.
        BoxWithConstraints(
            modifier = modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = verticalPad, bottom = 14.dp),
        ) {
            val portraitGauge = minOf(
                gaugeSize,
                (maxWidth - 48.dp).coerceAtLeast(180.dp),
                (maxHeight * 0.40f).coerceAtLeast(180.dp),
            )
            val portraitSign = portraitGauge * 0.21f
            val signSafePad = 18.dp
            val gaugeTop = ((maxHeight - portraitGauge) / 2f).coerceAtLeast(signSafePad)
            val belowHeight = (maxHeight - gaugeTop - portraitGauge).coerceAtLeast(0.dp)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = (gaugeTop - signSafePad).coerceAtLeast(0.dp)),
                contentAlignment = Alignment.TopCenter,
            ) {
                GaugeWithSign(
                    state = state,
                    gaugeSize = portraitGauge,
                    signSize = portraitSign,
                    safePad = signSafePad,
                    animateInfinite = visible,
                )
            }

            val hasLanes = state.lanes.isNotEmpty()
            val hasCamera = state.cameraAhead
            val hasTrafficLight = state.trafficLight?.let {
                it.distanceM <= 300.0 && (it.phases.isNotEmpty() || it.directions.isNotEmpty())
            } == true
            val multiDirLight = (state.trafficLight?.directions?.size ?: 0) > 1
            val metrics = resolveCruiseLowerMetrics(
                belowHeight = belowHeight,
                showAvg = showAvg,
                hasLanes = hasLanes,
                hasCamera = hasCamera,
                hasTrafficLight = hasTrafficLight,
                multiDirLight = multiDirLight,
            )
            val sizeSpring = SlmMotion.motionOrSnap<Dp>(reducedMotion, SlmMotion.interactiveSpring())
            val portraitAvgSize by animateDpAsState(
                targetValue = metrics.avgDiameter,
                animationSpec = sizeSpring,
                label = "portraitAvgSize",
            )
            val animatedLaneHeight by animateDpAsState(
                targetValue = metrics.laneCellHeight,
                animationSpec = sizeSpring,
                label = "portraitLaneHeight",
            )
            val animatedLaneMinWidth by animateDpAsState(
                targetValue = metrics.laneCellMinWidth,
                animationSpec = sizeSpring,
                label = "portraitLaneMinWidth",
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(belowHeight)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring())),
                ) {
                    AnimatedVisibility(
                        visible = showAvg,
                        enter = avgEnter,
                        exit = avgExit,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(
                                14.dp,
                                Alignment.CenterHorizontally,
                            ),
                            modifier = Modifier.padding(bottom = if (hasLanes) metrics.avgBottomGap else 0.dp),
                        ) {
                            IntervalAvgCircle(
                                avgKmh = state.interval.avgKmh.roundToInt(),
                                state = state.intervalAvg,
                                limit = state.intervalLimit,
                                diameter = portraitAvgSize,
                                animateInfinite = visible,
                            )
                            if (metrics.pairAvgAndLight) {
                                TrafficLightCapsule(
                                    info = state.trafficLight,
                                    compact = true,
                                    fromTop = true,
                                    active = visible,
                                )
                            }
                        }
                    }
                    LaneGuide(
                        lanes = state.lanes,
                        visible = hasLanes,
                        cellHeight = animatedLaneHeight,
                        cellMinWidth = animatedLaneMinWidth,
                    )
                    CameraCapsule(
                        visible = hasCamera,
                        cameraType = state.cameraType,
                        distText = state.cameraDistText,
                        label = state.cameraLabel,
                        limit = state.cameraLimit,
                        compact = metrics.compactCapsules,
                        spacious = metrics.spaciousCapsules,
                    )
                    if (!metrics.pairAvgAndLight) {
                        TrafficLightCapsule(
                            info = state.trafficLight,
                            compact = metrics.compactCapsules,
                            spacious = metrics.spaciousCapsules,
                            active = visible,
                        )
                    }
                }
            }
        }
    }
}

internal enum class CruiseLowerTier { SPACIOUS, BALANCED, COMPACT }

internal data class CruiseLowerMetrics(
    val tier: CruiseLowerTier,
    val pairAvgAndLight: Boolean,
    val compactCapsules: Boolean,
    val spaciousCapsules: Boolean,
    val avgDiameter: Dp,
    val laneCellHeight: Dp,
    val laneCellMinWidth: Dp,
    val avgBottomGap: Dp,
)

/**
 * Deterministic 3-tier sizing for portrait lower-zone cruise elements below the fixed SpeedGauge.
 * Enlarges elements for glanceability when space is abundant and scales smoothly down under dense
 * concurrency while enforcing strict minimum readability floors.
 */
internal fun resolveCruiseLowerMetrics(
    belowHeight: Dp,
    showAvg: Boolean,
    hasLanes: Boolean,
    hasCamera: Boolean,
    hasTrafficLight: Boolean,
    multiDirLight: Boolean,
): CruiseLowerMetrics {
    val pairAvgAndLight = showAvg && hasTrafficLight
    val totalSlots = (if (showAvg) 1 else 0) +
        (if (hasLanes) 1 else 0) +
        (if (hasCamera) 1 else 0) +
        (if (hasTrafficLight && !pairAvgAndLight) 1 else 0)
    // Differentiate tight-height thresholds by concurrency & interval-ring presence so common
    // 360x780dp phones (belowHeight ~205dp) with 1-2 non-avg slots stay SPACIOUS instead of
    // being forced into COMPACT, while still guaranteeing zero clipping under extreme concurrency.
    val veryTightBelow = belowHeight < 170.dp
    val tightForAvgStack = showAvg && totalSlots >= 2 && belowHeight < 210.dp

    val tier = when {
        veryTightBelow || totalSlots >= 3 || pairAvgAndLight || tightForAvgStack -> CruiseLowerTier.COMPACT
        totalSlots <= 1 && !multiDirLight -> CruiseLowerTier.SPACIOUS
        !showAvg && totalSlots == 2 && !multiDirLight && belowHeight >= 195.dp -> CruiseLowerTier.SPACIOUS
        else -> CruiseLowerTier.BALANCED
    }

    return when (tier) {
        CruiseLowerTier.SPACIOUS -> CruiseLowerMetrics(
            tier = tier,
            pairAvgAndLight = false,
            compactCapsules = false,
            spaciousCapsules = true,
            avgDiameter = 128.dp,
            laneCellHeight = 68.dp,
            laneCellMinWidth = 58.dp,
            avgBottomGap = 12.dp,
        )
        CruiseLowerTier.BALANCED -> CruiseLowerMetrics(
            tier = tier,
            pairAvgAndLight = false,
            compactCapsules = false,
            spaciousCapsules = false,
            avgDiameter = 116.dp,
            laneCellHeight = 58.dp,
            laneCellMinWidth = 50.dp,
            avgBottomGap = 10.dp,
        )
        CruiseLowerTier.COMPACT -> {
            val squeezeWithAvg = showAvg && (veryTightBelow || (belowHeight < 210.dp && (totalSlots >= 3 || pairAvgAndLight)))
            CruiseLowerMetrics(
                tier = tier,
                pairAvgAndLight = pairAvgAndLight,
                compactCapsules = true,
                spaciousCapsules = false,
                // Explicit readability floors: avg >= 84dp, lane >= 40x36dp.
                avgDiameter = when {
                    veryTightBelow || squeezeWithAvg -> 84.dp
                    pairAvgAndLight -> 90.dp
                    else -> 94.dp
                },
                laneCellHeight = when {
                    veryTightBelow && showAvg -> 40.dp
                    squeezeWithAvg -> 44.dp
                    else -> 48.dp
                },
                laneCellMinWidth = when {
                    veryTightBelow && showAvg -> 36.dp
                    squeezeWithAvg -> 40.dp
                    else -> 42.dp
                },
                avgBottomGap = 8.dp,
            )
        }
    }
}

@Composable
private fun GaugeWithSign(
    state: CruiseUiState,
    gaugeSize: Dp,
    signSize: Dp,
    safePad: Dp = 14.dp,
    animateInfinite: Boolean = true,
) {
    val reducedMotion = rememberReducedMotion()
    var lastValidLimit by remember { mutableIntStateOf(state.limit?.takeIf { it > 0 } ?: 80) }
    SideEffect {
        val current = state.limit
        if (current != null && current > 0) {
            lastValidLimit = current
        }
    }
    val targetAngleDeg = speedGaugeAngleDeg(lastValidLimit.toFloat())
    val angleDeg by animateFloatAsState(
        targetValue = targetAngleDeg,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.GaugeSpring),
        label = "limitSignOrbitAngle",
    )
    val arcCenterRadius = gaugeSize * 0.47975f
    val orbitRadius = (arcCenterRadius - signSize * 0.20f).coerceAtLeast(0.dp)
    val rad = Math.toRadians(angleDeg.toDouble())
    val offsetX = orbitRadius * cos(rad).toFloat()
    val offsetY = orbitRadius * sin(rad).toFloat()

    // Symmetric all-around margin absorbs LimitSign's arc overhang, 1.06x pulse scale, and
    // ambient shadow at every posted limit (30..160 km/h) so no ancestor ever clips the ring.
    Box(
        modifier = Modifier.padding(safePad),
        contentAlignment = Alignment.Center,
    ) {
        SpeedGauge(
            speedKmh = state.speedKmh,
            overSpeed = state.overSpeed,
            diameter = gaugeSize,
            hasSpeed = state.showSpeed,
            animateInfinite = animateInfinite,
        )
        LimitSign(
            state.limit,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = offsetX, y = offsetY),
            size = signSize,
        )
    }
}