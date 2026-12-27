package com.zouhu.speedlimit.diag

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.zouhu.speedlimit.data.map.amap.AmapSdk
import com.zouhu.speedlimit.data.nav.AmapNavSource
import com.zouhu.speedlimit.data.nav.NavCameraConfig
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.data.settings.AppSettings
import com.zouhu.speedlimit.data.tts.TtsPlayer
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.domain.engine.NavAlertResolver
import com.zouhu.speedlimit.ui.CruiseUiState
import com.zouhu.speedlimit.ui.component.SlmSegmented
import com.zouhu.speedlimit.ui.component.SlmTopBar
import com.zouhu.speedlimit.ui.nav.NavHud
import com.zouhu.speedlimit.ui.nav.NavSearchScreen
import com.zouhu.speedlimit.ui.nav.NavStartGate
import com.zouhu.speedlimit.ui.nav.NavStartWindowEffect
import com.zouhu.speedlimit.ui.screen.MapLayer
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
 * Debug-only host for real AMap engine simulated navigation (`NaviType.EMULATOR = 2`).
 *
 * Drives the exact production [MapLayer], [NavHud], [NavAlertResolver], and MiMo [TtsPlayer]
 * against live AMap route planning, `AMapLaneInfo`, `updateCameraInfo`, and
 * `updateIntervalCameraInfo` callbacks. Isolated in `app/src/debug/` and mutually exclusive
 * with production `AimlessMode` via `AmapNaviCoordinator`.
 */
class AmapEmulatorNavActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AmapSdk.initialize(this)

        val settingsRepo = AppGraph.settingsRepository(this)
        val locationRepo = AppGraph.locationRepository(this)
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
            val gps by locationRepo.latest.collectAsStateWithLifecycle()
            val locStatus by locationRepo.status.collectAsStateWithLifecycle()

            AmapEmulatorNavScreen(
                settings = settings,
                hasLivePosition = locStatus.hasPosition,
                liveLat = gps.latitude,
                liveLng = gps.longitude,
                onSyncSystemBars = { dark ->
                    window.setBackgroundDrawable(
                        ColorDrawable(if (dark) 0xFF000000.toInt() else 0xFFF2F2F7.toInt()),
                    )
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                },
                onExit = { finish() },
            )
        }
    }
}

@Composable
private fun AmapEmulatorNavScreen(
    settings: AppSettings,
    hasLivePosition: Boolean,
    liveLat: Double,
    liveLng: Double,
    onSyncSystemBars: (Boolean) -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val settingsRepo = remember(appContext) { AppGraph.settingsRepository(appContext) }
    val navSource = remember { AmapNavSource() }
    val tts = remember(appContext) {
        TtsPlayer(
            context = appContext,
            apiKeyProvider = { settingsRepo.currentMimoKey() },
            voiceProvider = { settingsRepo.currentMimoVoice() },
        )
    }

    var speedKmh by rememberSaveable { mutableIntStateOf(AmapEmulatorConfig.DEFAULT_SPEED_KMH) }
    var drivingTiltDeg by rememberSaveable { mutableIntStateOf(AmapEmulatorConfig.DEFAULT_TILT_DEG) }
    var emulatorCameraHeight by rememberSaveable(settings.navCameraHeight) {
        mutableStateOf(settings.navCameraHeight)
    }
    var showSearch by remember { mutableStateOf(false) }
    var planningPresetId by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var paused by remember { mutableStateOf(false) }
    var controlsExpanded by remember { mutableStateOf(false) }
    var navDetached by remember { mutableStateOf(false) }
    var navRecenterKey by remember { mutableIntStateOf(0) }

    val startGate = remember { NavStartGate() }
    var pendingStart by remember { mutableIntStateOf(0) }

    fun cancelPendingStart() {
        startGate.cancel()
        pendingStart = 0
    }

    val currentTtsEnabled by rememberUpdatedState(settings.ttsEnabled)
    LaunchedEffect(navSource, context) {
        (context as? Activity)?.let { navSource.attach(it) }
    }
    LaunchedEffect(navSource) {
        navSource.attachVoice(tts) { currentTtsEnabled }
    }
    LaunchedEffect(settings.ttsEnabled, settings.navVoiceSource, settings.baiduVoiceMode) {
        navSource.setVoiceSettings(
            enabled = settings.ttsEnabled,
            source = settings.navVoiceSource,
            baiduMode = settings.baiduVoiceMode,
        )
    }
    LaunchedEffect(settings.navCameraHeight) {
        navSource.setCameraHeightMode(settings.navCameraHeight)
    }
    DisposableEffect(navSource) {
        onDispose {
            cancelPendingStart()
            navSource.release()
            tts.stop()
        }
    }

    val navActive by navSource.active.collectAsStateWithLifecycle()
    val nav by navSource.state.collectAsStateWithLifecycle()
    val navCarPose by navSource.carPose.collectAsStateWithLifecycle()
    val navMapOverlay by navSource.mapOverlay.collectAsStateWithLifecycle()
    val navInterval by navSource.navInterval.collectAsStateWithLifecycle()
    val crossProbe by navSource.crossProbe.collectAsStateWithLifecycle()
    val sceneRevision by navSource.sceneRevision.collectAsStateWithLifecycle()

    val systemDark = isSystemInDarkTheme()
    var currentHour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    val resolvedTheme = ThemePolicy.resolve(
        mode = settings.appearanceMode,
        systemDark = systemDark,
        navActive = navActive,
        hourOfDay = currentHour,
    )
    LaunchedEffect(navActive, resolvedTheme.naviAutoMode) {
        currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (!navActive || !resolvedTheme.naviAutoMode) return@LaunchedEffect
        while (true) {
            delay(60_000L)
            currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        }
    }
    val chromeDark = if (navActive) resolvedTheme.navDark else resolvedTheme.appDark
    LaunchedEffect(chromeDark) {
        onSyncSystemBars(chromeDark)
    }

    fun stopEmulator() {
        cancelPendingStart()
        planningPresetId = null
        paused = false
        controlsExpanded = false
        navDetached = false
        navSource.stop()
    }

    NavStartWindowEffect(
        pendingStart = pendingStart,
        live = true,
        showSearch = showSearch,
        consume = startGate::consume,
        onCancel = { cancelPendingStart() },
        onStart = {
            pendingStart = 0
            paused = false
            navDetached = false
            NavTrace.log("AMAP_EMU", "starting emulator after search preview disposal speed=$speedKmh")
            if (!navSource.startGuide(emulator = true, emulatorSpeedKmh = speedKmh)) {
                errorMessage = "模拟导航启动失败"
                showSearch = true
            }
        },
    )

    BackHandler(enabled = navActive || showSearch || pendingStart != 0) {
        when {
            navActive -> stopEmulator()
            pendingStart != 0 -> cancelPendingStart()
            showSearch -> {
                navSource.clearPreviewRoute()
                showSearch = false
            }
        }
    }

    val origin = remember(hasLivePosition, liveLat, liveLng) {
        AmapEmulatorConfig.resolveOrigin(
            hasLivePosition = hasLivePosition,
            liveLat = liveLat,
            liveLng = liveLng,
        )
    }

    fun startPreset(preset: AmapEmulatorConfig.PresetRoute) {
        if (planningPresetId != null) return
        errorMessage = null
        planningPresetId = preset.id
        navSource.plan(
            start = preset.startGcj02,
            end = preset.endGcj02,
            endUid = "",
            endName = preset.endName,
            startIsGcj02 = true,
        ) { ok ->
            planningPresetId = null
            if (!ok) {
                errorMessage = "路线规划失败，请检查网络与高德 Key"
                return@plan
            }
            paused = false
            navDetached = false
            val started = navSource.startGuide(emulator = true, emulatorSpeedKmh = speedKmh)
            if (!started) {
                errorMessage = "模拟导航启动失败"
            }
        }
    }

    SpeedLimitMeterTheme(darkTheme = resolvedTheme.appDark) {
        val colors = LocalSlmColors.current
        val reducedMotion = rememberReducedMotion()
        val progress = remember { Animatable(1f) }

        Box(Modifier.fillMaxSize().background(colors.bg)) {
            when {
                navActive -> {
                    val navAlert = remember(nav, navInterval, settings.thresholdPct) {
                        NavAlertResolver.resolve(
                            nav = nav,
                            cruise = navInterval,
                            thresholdPct = settings.thresholdPct,
                        )
                    }
                    MapLayer(
                        ak = settings.mapAk,
                        latitude = origin.pointWgs84.lat,
                        longitude = origin.pointWgs84.lng,
                        hasPosition = true,
                        showStatic = true,
                        loadStatic = true,
                        homeScale = 1f,
                        progress = progress,
                        homeSettled = false,
                        route = nav.route,
                        fitRoute = false,
                        resetKey = sceneRevision,
                        navActive = true,
                        navFullView = nav.fullView,
                        navCameraHeight = emulatorCameraHeight,
                        navDrivingTiltDeg = drivingTiltDeg.toFloat(),
                        navCarPose = navCarPose,
                        navMapOverlay = navMapOverlay,
                        darkMap = resolvedTheme.mapDark,
                        mapStyle = settings.mapStyle,
                        trafficEnabled = settings.mapTrafficEnabled,
                        navRecenterKey = navRecenterKey,
                        onNavBrowseChanged = { detached -> navDetached = detached },
                        modifier = Modifier.fillMaxSize(),
                    )
                    SpeedLimitMeterTheme(darkTheme = resolvedTheme.navDark) {
                        NavHud(
                            nav = nav,
                            alert = navAlert,
                            onExit = { stopEmulator() },
                            onToggleFullView = {
                                navSource.setFullView(!nav.fullView)
                            },
                            navDetached = navDetached,
                            onNavRecenter = { navRecenterKey += 1 },
                            modifier = Modifier.fillMaxSize(),
                        )
                        EmulatorLiveControlOverlay(
                            speedKmh = speedKmh,
                            drivingTiltDeg = drivingTiltDeg,
                            cameraHeightMode = emulatorCameraHeight,
                            crossProbe = crossProbe,
                            paused = paused,
                            expanded = controlsExpanded,
                            onToggleExpand = { controlsExpanded = !controlsExpanded },
                            onSelectSpeed = { nextSpeed ->
                                val clamped = AmapEmulatorConfig.clampSpeed(nextSpeed)
                                speedKmh = clamped
                                navSource.setEmulatorSpeed(clamped)
                            },
                            onSelectTilt = { nextTilt ->
                                val clamped = AmapEmulatorConfig.clampTilt(nextTilt)
                                drivingTiltDeg = clamped
                                NavTrace.log("AMAP_EMU", "tilt=$clamped camHeight=$emulatorCameraHeight")
                            },
                            onSelectCameraHeight = { nextHeight ->
                                val normalized = NavCameraConfig.normalize(nextHeight)
                                emulatorCameraHeight = normalized
                                NavTrace.log("AMAP_EMU", "camHeight=$normalized tilt=$drivingTiltDeg")
                            },
                            onTogglePause = {
                                val nextPaused = !paused
                                paused = nextPaused
                                navSource.setEmulatorPaused(nextPaused)
                            },
                            modifier = Modifier
                                .align(BiasAlignment(1f, 0.08f))
                                .padding(end = 12.dp),
                        )
                    }
                }

                showSearch -> {
                    val searchCruise = remember(origin, settings) {
                        CruiseUiState(
                            hasPosition = true,
                            latitude = origin.pointWgs84.lat,
                            longitude = origin.pointWgs84.lng,
                            mapAk = settings.mapAk,
                            mapStyle = settings.mapStyle,
                            appearanceMode = settings.appearanceMode,
                        )
                    }
                    NavSearchScreen(
                        source = navSource,
                        cruise = searchCruise,
                        onStartNav = {
                            errorMessage = null
                            pendingStart = startGate.request()
                            showSearch = false
                        },
                        onBack = {
                            navSource.clearPreviewRoute()
                            showSearch = false
                        },
                    )
                }

                else -> {
                    EmulatorHubContent(
                        origin = origin,
                        speedKmh = speedKmh,
                        planningPresetId = planningPresetId,
                        errorMessage = errorMessage,
                        amapReady = AmapSdk.available,
                        onSelectSpeed = { speedKmh = AmapEmulatorConfig.clampSpeed(it) },
                        onOpenSearch = {
                            errorMessage = null
                            showSearch = true
                        },
                        onSelectPreset = { startPreset(it) },
                        onBack = onExit,
                    )
                }
            }

            AnimatedVisibility(
                visible = pendingStart != 0 && !navActive,
                modifier = Modifier.align(Alignment.Center),
                enter = fadeIn(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)) +
                    scaleIn(
                        SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring),
                        initialScale = 0.94f,
                    ),
                exit = fadeOut(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)),
            ) {
                SpeedLimitMeterTheme(darkTheme = resolvedTheme.navDark) {
                    Box(
                        modifier = Modifier
                            .slmFloatingCard(shape = SlmShapes.pill, strongBorder = true)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "正在启动模拟导航…",
                            color = LocalSlmColors.current.text,
                            style = SlmTypography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmulatorHubContent(
    origin: AmapEmulatorConfig.EffectiveOrigin,
    speedKmh: Int,
    planningPresetId: String?,
    errorMessage: String?,
    amapReady: Boolean,
    onSelectSpeed: (Int) -> Unit,
    onOpenSearch: () -> Unit,
    onSelectPreset: (AmapEmulatorConfig.PresetRoute) -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val speedLabels = remember { AmapEmulatorConfig.SPEED_PRESETS.map { "$it" } }
    val selectedSpeedIdx = AmapEmulatorConfig.SPEED_PRESETS.indexOf(speedKmh).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        SlmTopBar(title = "高德真实模拟导航", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.xs),
            verticalArrangement = Arrangement.spacedBy(SlmSpace.sectionGap),
        ) {
            if (!amapReady) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SlmShapes.lg)
                        .background(colors.redDim)
                        .border(0.5.dp, colors.red.copy(alpha = 0.35f), SlmShapes.lg)
                        .padding(SlmSpace.md),
                ) {
                    Text(
                        text = "高德 Key 未就绪，请先在设置中配置高德 Android Key",
                        color = colors.red,
                        style = SlmTypography.bodySmall,
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SlmShapes.lg)
                        .background(colors.amberDim)
                        .border(0.5.dp, colors.amber.copy(alpha = 0.4f), SlmShapes.lg)
                        .padding(SlmSpace.md),
                ) {
                    Text(
                        text = errorMessage,
                        color = colors.amber,
                        style = SlmTypography.bodySmall,
                    )
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "模拟参数",
                    color = colors.muted,
                    style = SlmTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    modifier = Modifier.padding(start = SlmSpace.screenH, bottom = SlmSpace.xs),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SlmShapes.lg)
                        .background(colors.surface)
                        .border(0.5.dp, colors.hairline, SlmShapes.lg),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.rowV),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("搜索起点", color = colors.text, style = SlmTypography.bodyMedium)
                        Text(
                            text = origin.label,
                            color = if (origin.liveGps) colors.accent else colors.muted,
                            style = SlmTypography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = SlmSpace.screenH),
                        thickness = 0.5.dp,
                        color = colors.hairline,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.rowV),
                        verticalArrangement = Arrangement.spacedBy(SlmSpace.sm),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("模拟车速", color = colors.text, style = SlmTypography.bodyMedium)
                            Text(
                                text = "$speedKmh km/h",
                                color = colors.accent,
                                style = SlmTypeTokens.tabular.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                        SlmSegmented(
                            options = speedLabels,
                            selectedIndex = selectedSpeedIdx,
                            onSelect = { idx -> onSelectSpeed(AmapEmulatorConfig.SPEED_PRESETS[idx]) },
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(SlmShapes.pill)
                    .background(if (amapReady) colors.accent else colors.accent.copy(alpha = 0.38f))
                    .slmPressable(
                        enabled = amapReady && planningPresetId == null,
                        onClickLabel = "搜索任意目的地并模拟导航",
                        onClick = onOpenSearch,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "搜索任意目的地",
                    color = Color.White,
                    style = SlmTypography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    softWrap = false,
                )
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "快捷路线",
                    color = colors.muted,
                    style = SlmTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    modifier = Modifier.padding(start = SlmSpace.screenH, bottom = SlmSpace.xs),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SlmShapes.lg)
                        .background(colors.surface)
                        .border(0.5.dp, colors.hairline, SlmShapes.lg),
                ) {
                    AmapEmulatorConfig.PRESET_ROUTES.forEachIndexed { idx, preset ->
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = SlmSpace.screenH),
                                thickness = 0.5.dp,
                                color = colors.hairline,
                            )
                        }
                        val busy = planningPresetId == preset.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .slmPressable(
                                    enabled = amapReady && planningPresetId == null,
                                    pressedScale = 0.985f,
                                    onClickLabel = preset.title,
                                    onClick = { onSelectPreset(preset) },
                                )
                                .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.rowV),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(SlmSpace.sm),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = preset.title,
                                    color = colors.text,
                                    style = SlmTypography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = preset.subtitle,
                                    color = colors.muted,
                                    style = SlmTypography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = if (busy) "规划中…" else "模拟",
                                color = colors.accent,
                                style = SlmTypography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(SlmSpace.sectionGap))
        }
    }
}

@Composable
private fun EmulatorLiveControlOverlay(
    speedKmh: Int,
    drivingTiltDeg: Int,
    cameraHeightMode: String,
    crossProbe: AmapNavSource.CrossProbeSnapshot,
    paused: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSelectSpeed: (Int) -> Unit,
    onSelectTilt: (Int) -> Unit,
    onSelectCameraHeight: (String) -> Unit,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val crossHits = crossProbe.modelShowCount + crossProbe.realShowCount
    val pillLabel = buildString {
        append(if (paused) "模拟暂停" else "模拟 $speedKmh")
        append(" · ${drivingTiltDeg}°")
        if (crossHits > 0) append(" · 路口$crossHits")
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .slmFloatingCard(shape = SlmShapes.pill, strongBorder = true)
                .slmPressable(
                    onClickLabel = "展开或收起模拟控制",
                    onClick = onToggleExpand,
                )
                .padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = pillLabel,
                color = if (paused) colors.amber else colors.accent,
                style = SlmTypeTokens.tabular.copy(
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }

        if (expanded) {
            Column(
                modifier = Modifier
                    .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AmapEmulatorConfig.SPEED_PRESETS.forEach { preset ->
                        val active = preset == speedKmh
                        Box(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(SlmShapes.md)
                                .background(if (active) colors.accentDim else colors.surface2)
                                .border(
                                    0.5.dp,
                                    if (active) colors.accent else Color.Transparent,
                                    SlmShapes.md,
                                )
                                .slmPressable(
                                    onClickLabel = "设置模拟车速 $preset",
                                    onClick = { onSelectSpeed(preset) },
                                )
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = preset.toString(),
                                color = if (active) colors.accent else colors.text,
                                style = SlmTypeTokens.tabular.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AmapEmulatorConfig.TILT_PRESETS.forEach { tiltPreset ->
                        val active = tiltPreset == drivingTiltDeg
                        Box(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(SlmShapes.md)
                                .background(if (active) colors.accentDim else colors.surface2)
                                .border(
                                    0.5.dp,
                                    if (active) colors.accent else Color.Transparent,
                                    SlmShapes.md,
                                )
                                .slmPressable(
                                    onClickLabel = "设置俯仰角 ${tiltPreset}度",
                                    onClick = { onSelectTilt(tiltPreset) },
                                )
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${tiltPreset}°",
                                color = if (active) colors.accent else colors.text,
                                style = SlmTypeTokens.tabular.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    NavCameraConfig.OPTIONS.forEach { opt ->
                        val active = opt.id == cameraHeightMode
                        Box(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(SlmShapes.md)
                                .background(if (active) colors.accentDim else colors.surface2)
                                .border(
                                    0.5.dp,
                                    if (active) colors.accent else Color.Transparent,
                                    SlmShapes.md,
                                )
                                .slmPressable(
                                    onClickLabel = "切换视角 ${opt.label}",
                                    onClick = { onSelectCameraHeight(opt.id) },
                                )
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = opt.label,
                                color = if (active) colors.accent else colors.text,
                                style = SlmTypography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Text(
                    text = AmapEmulatorConfig.formatCrossProbeSummary(crossProbe),
                    color = if (crossHits > 0) colors.accent else colors.muted,
                    style = SlmTypography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
                Box(
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .clip(SlmShapes.md)
                        .background(if (paused) colors.accentDim else colors.surface2)
                        .slmPressable(
                            onClickLabel = if (paused) "继续模拟" else "暂停模拟",
                            onClick = onTogglePause,
                        )
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (paused) "继续行驶" else "暂停模拟",
                        color = if (paused) colors.accent else colors.text,
                        style = SlmTypography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
