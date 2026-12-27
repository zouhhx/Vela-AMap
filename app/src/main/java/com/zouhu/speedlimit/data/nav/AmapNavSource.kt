package com.zouhu.speedlimit.data.nav

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.amap.api.navi.AMapNavi
import com.amap.api.navi.AMapNaviDriveListener
import com.amap.api.navi.ParallelRoadListener
import com.amap.api.navi.enums.AMapNaviParallelRoadStatus
import com.amap.api.navi.enums.BroadcastMode
import com.amap.api.navi.enums.CarEnterCameraStatus
import com.amap.api.navi.enums.NaviType
import com.amap.api.navi.enums.PathPlanningStrategy
import com.amap.api.navi.model.AMapCalcRouteResult
import com.amap.api.navi.model.AMapLaneInfo
import com.amap.api.navi.model.AMapModelCross
import com.amap.api.navi.model.AMapNaviCameraInfo
import com.amap.api.navi.model.AMapNaviCross
import com.amap.api.navi.model.AMapNaviDriveComfort
import com.amap.api.navi.model.AMapNaviDriveEvent
import com.amap.api.navi.model.AMapNaviLocation
import com.amap.api.navi.model.AMapNaviPath
import com.amap.api.navi.model.AMapNaviRouteNotifyData
import com.amap.api.navi.model.AMapNaviTrafficFacilityInfo
import com.amap.api.navi.model.AMapServiceAreaInfo
import com.amap.api.navi.model.AimLessModeCongestionInfo
import com.amap.api.navi.model.AimLessModeStat
import com.amap.api.navi.model.NaviInfo
import com.amap.api.navi.model.NaviLatLng
import com.amap.api.navi.model.NaviPoi
import com.amap.api.maps.model.LatLng
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.map.amap.AmapNaviCoordinator
import com.zouhu.speedlimit.data.map.amap.AmapSdk
import com.zouhu.speedlimit.data.map.baidu.CoordUtil
import com.zouhu.speedlimit.data.settings.SecretRedaction
import com.zouhu.speedlimit.data.tts.CompactTtsDispatcher
import com.zouhu.speedlimit.data.tts.NativeTtsDispatcher
import com.zouhu.speedlimit.data.tts.NavSpeaker
import com.zouhu.speedlimit.data.tts.NavVoiceCue
import com.zouhu.speedlimit.data.tts.VoiceConfig
import com.zouhu.speedlimit.data.tts.navVoiceCue
import com.zouhu.speedlimit.domain.engine.CruiseEnforcementSnapshot
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.IntervalSnapshot
import com.zouhu.speedlimit.domain.model.NavCamera
import com.zouhu.speedlimit.domain.model.NavEta
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.domain.model.NavState
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import com.zouhu.speedlimit.provider.amap.AmapMappers
import com.zouhu.speedlimit.provider.amap.AmapNavCamera
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Headless AMap navigation source.
 *
 * Uses [AMapNavi] strictly for route planning, turn-by-turn guidance callbacks, structured
 * lanes (`AMapLaneInfo`), native speed/interval cameras (`updateCameraInfo` /
 * `updateIntervalCameraInfo`), and speech text (`onGetNavigationText` -> MiMo `TtsPlayer`),
 * while our own persistent AMap `TextureMapView` + Compose `NavHud` render the map and UI.
 */
class AmapNavSource : NavSource {
    data class RouteTab(
        val label: String,
        val lengthM: Int,
        val timeSec: Int,
        val lights: Int,
        val tollCostYuan: Int = 0,
    )

    data class NavCarPose(
        val lat: Double = 0.0,
        val lng: Double = 0.0,
        val bearing: Float = 0f,
        val valid: Boolean = false,
    )

    /**
     * Redacted Stage-A probe telemetry for AMap junction enlarged-view callbacks
     * (`showModeCross` / `showCross`). Carries zero coordinates and zero road names.
     */
    data class CrossProbeSnapshot(
        val activeKind: String = "none",
        val modelShowCount: Int = 0,
        val realShowCount: Int = 0,
        val lastModelBytes: Int = 0,
        val lastRealWidth: Int = 0,
        val lastRealHeight: Int = 0,
        val lastRealFormat: Int = -1,
        val lastEvent: String = "none",
    )

    private val _state = MutableStateFlow(NavUiState())
    override val state: StateFlow<NavUiState> = _state.asStateFlow()

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _routeTabs = MutableStateFlow<List<RouteTab>>(emptyList())
    val routeTabs: StateFlow<List<RouteTab>> = _routeTabs.asStateFlow()

    private val _selectedRouteIndex = MutableStateFlow(0)
    val selectedRouteIndex: StateFlow<Int> = _selectedRouteIndex.asStateFlow()

    private val _sceneRevision = MutableStateFlow(0)
    val sceneRevision: StateFlow<Int> = _sceneRevision.asStateFlow()

    private val _sdkNightMode = MutableStateFlow<Boolean?>(null)
    val sdkNightMode: StateFlow<Boolean?> = _sdkNightMode.asStateFlow()

    /** Real-time GCJ-02 car pose from AMapNavi for headless 3D TextureMapView camera follow. */
    private val _carPose = MutableStateFlow(NavCarPose())
    val carPose: StateFlow<NavCarPose> = _carPose.asStateFlow()

    /** Navigation-time traffic ribbon, passed-route progress, and 3D turn-arrow geometry. */
    private val _mapOverlay = MutableStateFlow(NavMapOverlayState())
    val mapOverlay: StateFlow<NavMapOverlayState> = _mapOverlay.asStateFlow()

    /** Navigation-time interval speed measurement snapshot supplied by AMapNavi. */
    private val _navInterval = MutableStateFlow(CruiseEnforcementSnapshot())
    val navInterval: StateFlow<CruiseEnforcementSnapshot> = _navInterval.asStateFlow()

    /** Redacted junction enlarged-view (`showModeCross` / `showCross`) diagnostic probe state. */
    private val _crossProbe = MutableStateFlow(CrossProbeSnapshot())
    val crossProbe: StateFlow<CrossProbeSnapshot> = _crossProbe.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val voiceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var voiceJob: Job? = null
    private var compactTtsDispatcher: CompactTtsDispatcher? = null
    private var nativeTtsDispatcher: NativeTtsDispatcher? = null
    private val navWakeLock = NavWakeLockGuard()

    @Volatile
    private var speaker: NavSpeaker? = null
    @Volatile
    private var voiceEnabled: Boolean = true
    @Volatile
    private var voiceSource: String = VoiceConfig.SOURCE_COMPACT
    @Volatile
    private var nativeVoiceMode: String = VoiceConfig.BAIDU_MODE_DETAILED
    @Volatile
    private var cameraHeightMode: String = NavCameraConfig.MODE_AUTO

    private var hostActivity: Activity? = null
    private var navi: AMapNavi? = null
    private var listenerAttached = false

    private var routeIds: List<Int> = emptyList()
    private var routePaths: List<List<NavPoint>> = emptyList()
    private var routeGeometries: List<NavRouteGeometry> = emptyList()
    @Volatile
    private var activeGeometry: NavRouteGeometry? = null
    private var overlayRouteRevision = 0
    @Volatile
    private var lastCurStep = 0
    @Volatile
    private var lastCurLink = 0
    @Volatile
    private var lastCurPoint = 0
    @Volatile
    private var lastStepRetainDistanceM = 0
    private var routeReady = false
    private var planInFlight = false
    private var pendingPlanCallback: ((Boolean) -> Unit)? = null
    private val planOwner = PlanRequestOwner()
    @Volatile
    private var activePlanToken = 0
    @Volatile
    private var pendingPlanEnd: NavPoint? = null
    @Volatile
    private var pendingPlanEndUid: String = ""
    private var planTimeoutRunnable: Runnable? = null
    // Guarded by main looper + monotonic token so off-main SDK callbacks and manual stop() never race.
    private val arrivalAutoExitToken = AtomicInteger(0)
    private var arrivalAutoExitRunnable: Runnable? = null
    private var arrivalMarkedAtMs: Long = 0L
    private var arrivalDeferredForNativeTts: Boolean = false
    @Volatile
    private var voiceEnabledSupplier: () -> Boolean = { true }

    @Volatile
    private var lastLocationSpeedKmh: Int = -1
    @Volatile
    private var lastLocationSpeedAtMs: Long = 0L

    private var lastLoggedSpeedLimit: Int? = SPEED_LIMIT_UNLOGGED
    private var lastCamLogSig: String? = null
    private var lastCamLogDistM: Int? = null
    private var lastIcamLogSig: String? = null
    private var lastIcamLogDistM: Int? = null
    private var loggedNaviStructuredInfo = false
    private var lastLoggedMatchNaviPath: Boolean? = null
    private var lastMatchLogAtMs: Long = 0L
    private var lastLoggedGpsWeak: Boolean? = null
    private var lastParallelRoadSig: String? = null
    private var lastCruiseProbeSig: String? = null
    private var lastCruiseProbeAtMs: Long = 0L

    @Volatile
    private var guideActive = false
    @Volatile
    private var emulatorActive = false

    fun bindHost(activity: Activity) {
        hostActivity = activity
    }

    fun attach(activity: Activity) {
        hostActivity = activity
        ensureNavi(activity)
    }

    private fun ensureNavi(activity: Activity): AMapNavi? {
        navi?.let { existing ->
            attachListener(existing)
            return existing
        }
        val instance = AmapNaviCoordinator.obtain(activity.applicationContext)
        if (instance == null) {
            _status.value = "导航授权失败，请检查高德 Key"
            return null
        }
        navi = instance
        attachListener(instance)
        applyBroadcastMode(instance)
        _status.value = "导航就绪"
        return instance
    }

    private fun attachListener(instance: AMapNavi) {
        if (listenerAttached) return
        runCatching {
            instance.addAMapNaviListener(naviListener)
            instance.addParallelRoadListener(parallelRoadListener)
            instance.setUseInnerVoice(false, true)
            instance.setCameraInfoUpdateEnabled(true)
            instance.naviSetting?.setMonitorCameraEnabled(true)
            listenerAttached = true
        }.onFailure { err ->
            NavTrace.log("AMAP_NAV", "addAMapNaviListener failed: ${err.javaClass.simpleName}")
        }
    }

    fun setThemeState(appDark: Boolean, navDark: Boolean, naviAutoMode: Boolean) {
        // Headless mode lets ThemePolicy + MapLayer drive AMap.MAP_TYPE_NAVI / MAP_TYPE_NAVI_NIGHT directly.
    }

    fun setCameraHeightMode(mode: String) {
        cameraHeightMode = NavCameraConfig.normalize(mode)
    }

    fun setVoiceSettings(enabled: Boolean, source: String, baiduMode: String) {
        voiceEnabled = enabled
        voiceSource = VoiceConfig.normalizeSource(source)
        nativeVoiceMode = VoiceConfig.normalizeBaiduMode(baiduMode)
        if (!enabled || voiceSource != VoiceConfig.SOURCE_BAIDU_NATIVE || nativeVoiceMode == VoiceConfig.BAIDU_MODE_MUTE) {
            nativeTtsDispatcher?.stopAll()
        }
        if (!enabled || voiceSource != VoiceConfig.SOURCE_COMPACT) {
            compactTtsDispatcher?.stopAll()
            runCatching { speaker?.stop() }
        }
        navi?.let { applyBroadcastMode(it) }
    }

    private fun applyBroadcastMode(instance: AMapNavi): Int {
        val mode = resolveSdkBroadcastMode(
            voiceEnabled = voiceEnabled,
            voiceSource = voiceSource,
            nativeVoiceMode = nativeVoiceMode,
        )
        runCatching {
            instance.setUseInnerVoice(false, true)
            instance.setBroadcastMode(mode)
        }
        return mode
    }

    fun attachVoice(speaker: NavSpeaker, enabled: () -> Boolean) {
        this.speaker = speaker
        this.voiceEnabledSupplier = enabled
        voiceJob?.cancel()
        compactTtsDispatcher?.close()
        nativeTtsDispatcher?.close()
        nativeTtsDispatcher = NativeTtsDispatcher(
            scope = voiceScope,
            onSpeakAndWait = { text -> speaker.speakAndWait(text, enabled()) },
            onSpeakAndWaitWithHints = { text, hints -> speaker.speakAndWait(text, enabled(), hints) },
            onStopCurrent = { runCatching { speaker.stop() } },
            onBeep = {},
            onPlayStateChanged = { playing ->
                if (!playing) onNativeArrivalSpeechSettled()
            },
        )
        compactTtsDispatcher = CompactTtsDispatcher(
            scope = voiceScope,
            onSpeakAndWait = { cue ->
                if (!guideActive || !enabled() || voiceSource != VoiceConfig.SOURCE_COMPACT) {
                    false
                } else {
                    NavTrace.log("TTS", "compact cue=${cue.key} text=${cue.text}")
                    speaker.speakAndWait(cue.text, true)
                }
            },
            onStopCurrent = { runCatching { speaker.stop() } },
            onCueFinished = { cue, _ ->
                if (cue.key == ARRIVE_CUE_KEY) {
                    onArrivalSpeechSettled()
                }
            },
            onTrace = { msg -> NavTrace.log("TTS", msg) },
        )
        voiceJob = voiceScope.launch {
            // Dedupe by `cue?.key` and dispatch through `CompactTtsDispatcher` (`speakAndWait`,
            // single pending slot, same-turn cooldown, and urgent/critical preemption) so
            // consecutive nodes never clip ongoing road-name synthesis mid-sentence (CE-014).
            compactVoiceCueFlow(_state) { guideActive }
                .collect { cue ->
                    if (cue == null) return@collect
                    if (!guideActive || !enabled() || voiceSource != VoiceConfig.SOURCE_COMPACT) {
                        if (cue.key == ARRIVE_CUE_KEY) {
                            onArrivalSpeechSettled()
                        }
                        return@collect
                    }
                    val accepted = compactTtsDispatcher?.submit(cue) == true
                    if (!accepted && cue.key == ARRIVE_CUE_KEY) {
                        onArrivalSpeechSettled()
                    }
                }
        }
    }

    fun detachVoice() {
        voiceJob?.cancel()
        voiceJob = null
        compactTtsDispatcher?.close()
        compactTtsDispatcher = null
        nativeTtsDispatcher?.close()
        nativeTtsDispatcher = null
        speaker = null
        voiceEnabledSupplier = { true }
    }

    /**
     * Plan multi-route driving options.
     *
     * By default [start] is WGS-84 from `LocationRepository` and [end] is already GCJ-02
     * from AMap Search; pass [startIsGcj02] = true when the caller already supplies GCJ-02.
     */
    fun plan(
        start: NavPoint,
        end: NavPoint,
        endUid: String?,
        endName: String = "终点",
        startIsGcj02: Boolean = false,
        onResult: (Boolean) -> Unit,
    ) {
        val act = hostActivity
        if (act == null) {
            _status.value = "导航组件不可用"
            onResult(false)
            return
        }
        val instance = ensureNavi(act)
        if (instance == null) {
            onResult(false)
            return
        }
        val (sLat, sLng) = if (startIsGcj02) {
            start.lat to start.lng
        } else {
            CoordUtil.wgs84ToGcj02(start.lat, start.lng)
        }
        if (!sLat.isFinite() || !sLng.isFinite() || !end.lat.isFinite() || !end.lng.isFinite()) {
            onResult(false)
            return
        }
        val token = planOwner.begin()
        activePlanToken = token
        cancelPlanTimeout()
        planInFlight = true
        pendingPlanCallback = onResult
        pendingPlanEnd = NavPoint(end.lat, end.lng)
        pendingPlanEndUid = endUid.orEmpty().trim()
        routeReady = false
        routeIds = emptyList()
        routePaths = emptyList()
        routeGeometries = emptyList()
        activeGeometry = null
        _routeTabs.value = emptyList()
        _selectedRouteIndex.value = 0
        _mapOverlay.value = NavMapOverlayState()
        if (!guideActive) {
            _state.update { it.copy(route = emptyList()) }
        }
        _status.value = "规划路线中…"

        val timeoutTask = Runnable {
            if (!planOwner.isCurrent(token) || !planInFlight) return@Runnable
            planTimeoutRunnable = null
            planInFlight = false
            routeReady = false
            _status.value = "算路超时"
            val cb = pendingPlanCallback
            pendingPlanCallback = null
            NavTrace.log("AMAP_ROUTE", "timeout token=$token")
            cb?.invoke(false)
        }
        planTimeoutRunnable = timeoutTask
        mainHandler.postDelayed(timeoutTask, PLAN_TIMEOUT_MS)

        val startPoi = NaviPoi("我的位置", LatLng(sLat, sLng), "")
        val endPoi = NaviPoi(endName.ifBlank { "终点" }, LatLng(end.lat, end.lng), endUid.orEmpty())
        val started = runCatching {
            instance.setMultipleRouteNaviMode(true)
            instance.calculateDriveRoute(
                startPoi,
                endPoi,
                emptyList(),
                DEFAULT_MULTI_ROUTE_STRATEGY,
            )
        }.onFailure { err ->
            NavTrace.log("AMAP_ROUTE", "calculateDriveRoute threw ${err.javaClass.simpleName}: ${err.message}")
        }.getOrDefault(false)

        if (!started && planOwner.isCurrent(token)) {
            cancelPlanTimeout()
            planInFlight = false
            pendingPlanCallback = null
            _status.value = "算路失败"
            onResult(false)
        }
    }

    private fun cancelPlanTimeout() {
        planTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        planTimeoutRunnable = null
    }

    fun selectRoute(index: Int) {
        if (index !in routeIds.indices) return
        _selectedRouteIndex.value = index
        routePaths.getOrNull(index)?.let { pts ->
            _state.update { it.copy(route = pts) }
        }
        routeGeometries.getOrNull(index)?.let { geo ->
            publishRouteGeometry(geo, includeTurnArrow = guideActive)
        }
        runCatching { navi?.selectRouteId(routeIds[index]) }
    }

    fun clearPreviewRoute() {
        if (guideActive) return
        planOwner.cancel()
        cancelPlanTimeout()
        planInFlight = false
        pendingPlanCallback = null
        pendingPlanEnd = null
        pendingPlanEndUid = ""
        routeReady = false
        routeIds = emptyList()
        routePaths = emptyList()
        routeGeometries = emptyList()
        activeGeometry = null
        _routeTabs.value = emptyList()
        _selectedRouteIndex.value = 0
        _mapOverlay.value = NavMapOverlayState()
        _state.value = NavUiState()
        _status.value = ""
    }

    fun startGuide(
        emulator: Boolean = false,
        emulatorSpeedKmh: Int = DEFAULT_EMULATOR_SPEED_KMH,
    ): Boolean {
        cancelArrivalAutoExit()
        val act = hostActivity ?: return false
        val instance = ensureNavi(act) ?: return false
        if (!routeReady || routeIds.isEmpty()) {
            _status.value = "导航启动失败：未算路"
            return false
        }
        val selectedId = routeIds.getOrNull(_selectedRouteIndex.value) ?: routeIds.first()
        val startPlan = resolveNaviStartPlan(
            debugBuild = BuildConfig.DEBUG,
            emulatorRequested = emulator,
            requestedSpeedKmh = emulatorSpeedKmh,
        )
        var appliedBroadcastMode = BroadcastMode.DETAIL
        val ok = runCatching {
            AmapNaviCoordinator.enterNavigation(act)
            instance.selectRouteId(selectedId)
            instance.setUseInnerVoice(false, true)
            // Verified via SDK 11.3.100 bytecode: `setCameraInfoUpdateEnabled(true)` forwards to
            // native `setTTSCameraIsOpen(true)` (while `naviSetting.setMonitorCameraEnabled` only
            // updates a Java boolean field).
            instance.setCameraInfoUpdateEnabled(true)
            instance.naviSetting?.setMonitorCameraEnabled(true)
            appliedBroadcastMode = applyBroadcastMode(instance)
            if (startPlan.emulatorSpeedKmh != null) {
                instance.setEmulatorNaviSpeed(startPlan.emulatorSpeedKmh)
            }
            instance.startNavi(startPlan.naviType)
        }.onFailure { err ->
            NavTrace.log("AMAP_NAV", "startNavi threw ${err.javaClass.simpleName}: ${err.message}")
            _status.value = "导航启动失败: ${err.javaClass.simpleName}"
        }.getOrDefault(false)

        if (ok) {
            navWakeLock.acquire { NavWakeLockGuard.createPlatformHandle(act.applicationContext) }
            runCatching {
                instance.setCameraInfoUpdateEnabled(true)
                instance.naviSetting?.setMonitorCameraEnabled(true)
            }
            guideActive = true
            emulatorActive = startPlan.naviType == NaviType.EMULATOR
            lastLocationSpeedKmh = -1
            lastLocationSpeedAtMs = 0L
            resetDiagLogDedupe()
            lastCurStep = 0
            lastCurLink = 0
            lastCurPoint = 0
            lastStepRetainDistanceM = 0
            val selectedGeo = routeGeometries.getOrNull(_selectedRouteIndex.value)
                ?: routeGeometries.firstOrNull()
                ?: runCatching { instance.naviPath }.getOrNull()?.let(::extractRouteGeometry)
            if (selectedGeo != null) {
                publishRouteGeometry(selectedGeo, includeTurnArrow = true)
                val firstPt = selectedGeo.points.firstOrNull()
                if (firstPt != null) {
                    val initBearing = AmapNavRouteVisuals.computeRouteBearingAt(
                        points = selectedGeo.points,
                        vertexIndex = 0f,
                    ) ?: 0f
                    _carPose.value = NavCarPose(
                        lat = firstPt.lat,
                        lng = firstPt.lng,
                        bearing = initBearing,
                        valid = true,
                    )
                }
            }
            _active.value = true
            _navInterval.value = CruiseEnforcementSnapshot()
            _crossProbe.value = CrossProbeSnapshot()
            _state.update {
                it.copy(
                    navState = NavState.TURN,
                    speedLimit = null,
                    camera = null,
                    arrived = false,
                    reroute = false,
                    fullView = false,
                )
            }
            NavTrace.log(
                "AMAP_NAV",
                "startNavi(type=${startPlan.naviType}, emuSpd=${startPlan.emulatorSpeedKmh}, bcast=$appliedBroadcastMode) ok routeId=$selectedId",
            )
        } else {
            navWakeLock.release()
            AmapNaviCoordinator.exitNavigation(act)
        }
        return ok
    }

    /** Debug-only: adjust AMap emulator speed while simulated navigation is running. */
    fun setEmulatorSpeed(speedKmh: Int) {
        if (!BuildConfig.DEBUG || !guideActive || !emulatorActive) return
        val clamped = clampEmulatorSpeed(speedKmh)
        runCatching { navi?.setEmulatorNaviSpeed(clamped) }
        NavTrace.log("AMAP_NAV", "setEmulatorNaviSpeed=$clamped")
    }

    /** Debug-only: pause or resume AMap emulator navigation. */
    fun setEmulatorPaused(paused: Boolean) {
        if (!BuildConfig.DEBUG || !guideActive || !emulatorActive) return
        runCatching {
            if (paused) navi?.pauseNavi() else navi?.resumeNavi()
        }
        NavTrace.log("AMAP_NAV", "emulatorPaused=$paused")
    }

    fun setFullView(fullView: Boolean, deferNativeHandover: Boolean = false) {
        if (!guideActive) return
        _state.update { it.copy(fullView = fullView) }
    }

    fun finishExitFullViewHandover() = Unit

    fun onUserNavGestureStarted() = Unit

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun cancelArrivalAutoExit() {
        arrivalAutoExitToken.incrementAndGet()
        runOnMain {
            arrivalAutoExitRunnable?.let { mainHandler.removeCallbacks(it) }
            arrivalAutoExitRunnable = null
            arrivalMarkedAtMs = 0L
            arrivalDeferredForNativeTts = false
        }
    }

    /**
     * Schedule the post-arrival return to the main map on the main looper (independent of
     * Compose lifecycle so locked/backgrounded arrivals still settle cleanly), while avoiding
     * cutting off in-flight MiMo arrival TTS under slow networks:
     *  - Compact TTS active: arm the safety cap (`ARRIVAL_AUTO_EXIT_MAX_WAIT_MS`) and let
     *    [onArrivalSpeechSettled] shorten the exit timer to `postTtsHold` once `speakAndWait`
     *    finishes (preserving at least `ARRIVAL_AUTO_EXIT_DELAY_MS` total banner time).
     *  - Native TTS / muted: arm `ARRIVAL_AUTO_EXIT_DELAY_MS`, and if native TTS is still
     *    playing at expiry, defer until playback finishes (bounded by `ARRIVAL_AUTO_EXIT_MAX_WAIT_MS`).
     */
    private fun scheduleArrivalAutoExit() {
        // Keep PARTIAL_WAKE_LOCK held (and refreshed) across the post-arrival TTS + delayed
        // auto-exit window; never release early in onArriveDestination (CE-015 / CE-010).
        navWakeLock.renewIfDue(force = true)
        val token = arrivalAutoExitToken.incrementAndGet()
        val expectCompactTts = speaker != null &&
            voiceEnabled &&
            voiceEnabledSupplier() &&
            voiceSource == VoiceConfig.SOURCE_COMPACT
        val initialDelayMs = resolveInitialArrivalAutoExitDelayMs(expectCompactArrivalTts = expectCompactTts)
        runOnMain {
            if (arrivalAutoExitToken.get() != token) return@runOnMain
            arrivalMarkedAtMs = SystemClock.elapsedRealtime()
            arrivalDeferredForNativeTts = false
            postArrivalExitOnMain(token, initialDelayMs)
        }
    }

    private fun onArrivalSpeechSettled() {
        runOnMain {
            val token = arrivalAutoExitToken.get()
            if (arrivalMarkedAtMs == 0L ||
                !shouldAutoExitAfterArrival(guideActive, _active.value, _state.value.arrived)
            ) {
                return@runOnMain
            }
            val elapsedMs = (SystemClock.elapsedRealtime() - arrivalMarkedAtMs).coerceAtLeast(0L)
            val delayMs = resolvePostArrivalTtsDelayMs(elapsedSinceArrivalMs = elapsedMs)
            postArrivalExitOnMain(token, delayMs)
        }
    }

    private fun onNativeArrivalSpeechSettled() {
        runOnMain {
            if (!arrivalDeferredForNativeTts) return@runOnMain
            arrivalDeferredForNativeTts = false
            onArrivalSpeechSettled()
        }
    }

    private fun postArrivalExitOnMain(token: Int, delayMs: Long) {
        arrivalAutoExitRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            arrivalAutoExitRunnable = null
            if (arrivalAutoExitToken.get() != token) return@Runnable
            if (!shouldAutoExitAfterArrival(guideActive, _active.value, _state.value.arrived)) {
                return@Runnable
            }
            val elapsedMs = if (arrivalMarkedAtMs > 0L) {
                (SystemClock.elapsedRealtime() - arrivalMarkedAtMs).coerceAtLeast(0L)
            } else {
                ARRIVAL_AUTO_EXIT_DELAY_MS
            }
            if (shouldDeferArrivalAutoExitForNativeTts(
                    voiceSource = voiceSource,
                    nativeTtsPlaying = nativeTtsDispatcher?.isPlaying == true,
                    elapsedSinceArrivalMs = elapsedMs,
                )
            ) {
                arrivalDeferredForNativeTts = true
                val remainingCapMs = (ARRIVAL_AUTO_EXIT_MAX_WAIT_MS - elapsedMs).coerceAtLeast(0L)
                postArrivalExitOnMain(token, remainingCapMs)
                return@Runnable
            }
            NavTrace.log("AMAP_NAV", "arrival auto exit after ${elapsedMs}ms")
            stop()
        }
        arrivalAutoExitRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs.coerceAtLeast(0L))
    }

    fun stop() {
        cancelArrivalAutoExit()
        val wasActive = guideActive
        guideActive = false
        emulatorActive = false
        planOwner.cancel()
        cancelPlanTimeout()
        planInFlight = false
        pendingPlanCallback = null
        pendingPlanEnd = null
        pendingPlanEndUid = ""
        lastLocationSpeedKmh = -1
        lastLocationSpeedAtMs = 0L
        resetDiagLogDedupe()
        _active.value = false
        _carPose.value = NavCarPose()
        _navInterval.value = CruiseEnforcementSnapshot()
        _crossProbe.value = CrossProbeSnapshot()
        compactTtsDispatcher?.stopAll()
        nativeTtsDispatcher?.stopAll()
        runCatching { speaker?.stop() }
        navWakeLock.release()
        if (wasActive) {
            runCatching { navi?.stopNavi() }
            hostActivity?.let { AmapNaviCoordinator.exitNavigation(it) }
            _sceneRevision.value += 1
        }
        routeReady = false
        routeIds = emptyList()
        routePaths = emptyList()
        routeGeometries = emptyList()
        activeGeometry = null
        lastCurStep = 0
        lastCurLink = 0
        lastCurPoint = 0
        lastStepRetainDistanceM = 0
        _routeTabs.value = emptyList()
        _selectedRouteIndex.value = 0
        _mapOverlay.value = NavMapOverlayState()
        _state.value = NavUiState()
        _status.value = ""
    }

    fun release() {
        stop()
        navWakeLock.release(clearHandle = true)
        detachVoice()
        if (listenerAttached) {
            runCatching { navi?.removeAMapNaviListener(naviListener) }
            runCatching { navi?.removeParallelRoadListener(parallelRoadListener) }
            listenerAttached = false
        }
        hostActivity = null
    }

    private fun handleRouteSuccess(ids: IntArray?, calcRouteType: Int = -1) {
        val capturedToken = activePlanToken
        mainHandler.post {
            val tokenCurrent = planOwner.isCurrent(capturedToken)
            if (!shouldConsumeRouteCallback(
                    planInFlight = planInFlight,
                    guideActive = guideActive,
                    planTokenCurrent = tokenCurrent,
                )
            ) {
                return@post
            }
            val instance = navi
            val pathsMap = runCatching { instance?.naviPaths }.getOrNull().orEmpty()
            val orderedIds = ids?.toList()?.filter { pathsMap.containsKey(it) }
                ?.ifEmpty { pathsMap.keys.toList() }
                ?: pathsMap.keys.toList()

            // When a new plan is in flight (not a live reroute), reject stale callbacks from an
            // earlier destination that arrived after the user already switched destinations.
            if (planInFlight && !guideActive && orderedIds.isNotEmpty()) {
                val firstPath = pathsMap[orderedIds.first()]
                val endPoi = runCatching { firstPath?.endPoi }.getOrNull()
                val endPoiCoord = endPoi?.coordinate?.let { NavPoint(it.latitude, it.longitude) }
                val endPoint = runCatching { firstPath?.endPoint }.getOrNull()
                    ?.let { NavPoint(it.latitude, it.longitude) }
                if (!matchesPlannedDestination(
                        expectedEnd = pendingPlanEnd,
                        expectedUid = pendingPlanEndUid,
                        actualEndPoiCoord = endPoiCoord,
                        actualEndPoiUid = endPoi?.poiId,
                        actualEndPoint = endPoint,
                    )
                ) {
                    NavTrace.log("AMAP_ROUTE", "drop stale route success token=$capturedToken")
                    return@post
                }
            }

            val hadPlan = planInFlight && tokenCurrent
            if (hadPlan) {
                cancelPlanTimeout()
                planInFlight = false
            }

            if (orderedIds.isEmpty()) {
                val cb = if (hadPlan) pendingPlanCallback else null
                if (hadPlan) pendingPlanCallback = null
                _status.value = "算路失败：无可用路线"
                cb?.invoke(false)
                return@post
            }

            val tabs = ArrayList<RouteTab>(orderedIds.size)
            val paths = ArrayList<List<NavPoint>>(orderedIds.size)
            val geometries = ArrayList<NavRouteGeometry>(orderedIds.size)
            orderedIds.forEachIndexed { idx, id ->
                val path: AMapNaviPath = pathsMap[id] ?: return@forEachIndexed
                val label = path.labels?.takeIf { it.isNotBlank() }
                    ?.substringBefore(",")
                    ?: "方案 ${idx + 1}"
                tabs += RouteTab(
                    label = label,
                    lengthM = path.allLength,
                    timeSec = path.allTime,
                    lights = path.trafficLightCount,
                    tollCostYuan = path.tollCost.coerceAtLeast(0),
                )
                val geo = extractRouteGeometry(path)
                geometries += geo
                paths += geo.points
            }

            val engineMainPath = if (guideActive) runCatching { instance?.naviPath }.getOrNull() else null
            val engineMainRouteId = engineMainPath?.let { mainPath ->
                pathsMap.entries.firstOrNull { it.value === mainPath }?.key
            }
            val selectedIdx = resolveActiveRouteIndex(
                guideActive = guideActive,
                orderedIds = orderedIds,
                engineMainRouteId = engineMainRouteId,
            ).coerceIn(0, (paths.size - 1).coerceAtLeast(0))

            routeIds = orderedIds
            routePaths = paths
            routeGeometries = geometries
            routeReady = paths.isNotEmpty()
            _routeTabs.value = tabs
            _selectedRouteIndex.value = selectedIdx
            if (paths.isNotEmpty()) {
                _state.update { it.copy(route = paths[selectedIdx]) }
                publishRouteGeometry(geometries[selectedIdx], includeTurnArrow = guideActive)
                // `selectRouteId` wraps native `selectedRouteBeforeNavi` (pre-guidance selection).
                // During live yaw/TMC reroutes (`guideActive == true`), C++ has already switched
                // its active main path; do not force pre-nav `orderedIds[0]` over it.
                if (!guideActive) {
                    runCatching { instance?.selectRouteId(orderedIds[selectedIdx]) }
                }
            }
            _status.value = "算路成功"
            val cb = if (hadPlan) pendingPlanCallback else null
            if (hadPlan) pendingPlanCallback = null
            cb?.invoke(routeReady)
            val activeRouteId = orderedIds.getOrNull(selectedIdx)
            val selectedRouteCams = activeRouteId?.let { pathsMap[it] }
                ?.let { runCatching { it.allCameras }.getOrNull() }
                .orEmpty()
                .map { c ->
                    AmapNavCamera(
                        cameraType = c.cameraType,
                        distanceM = c.cameraDistance,
                        speedLimitKmh = c.cameraSpeed,
                        latitude = 0.0,
                        longitude = 0.0,
                    )
                }
            NavTrace.log(
                "AMAP_ROUTE",
                "success calcType=$calcRouteType routes=${tabs.size} " +
                    "selIdx=$selectedIdx firstPts=${paths.getOrNull(selectedIdx)?.size ?: 0} " +
                    summarizeRouteCameras(selectedRouteCams),
            )
            val routeStructRaw = runCatching { instance?.structuredInfoInRoute }.getOrNull()
            NavTrace.log("AMAP_STRUCT", "route=${summarizeStructuredInfoJson(routeStructRaw)}")
        }
    }

    private fun handleRouteFailure(code: Int, calcRouteType: Int, detail: String?) {
        val capturedToken = activePlanToken
        mainHandler.post {
            val tokenCurrent = planOwner.isCurrent(capturedToken)
            if (!shouldConsumeRouteCallback(
                    planInFlight = planInFlight,
                    guideActive = guideActive,
                    planTokenCurrent = tokenCurrent,
                )
            ) {
                return@post
            }
            val hadPlan = planInFlight && tokenCurrent
            if (hadPlan) {
                cancelPlanTimeout()
                planInFlight = false
            }
            routeReady = false
            _status.value = "算路失败 code=$code"
            val cb = if (hadPlan) pendingPlanCallback else null
            if (hadPlan) pendingPlanCallback = null
            cb?.invoke(false)
            NavTrace.log("AMAP_ROUTE", "failure code=$code calcType=$calcRouteType detail=${detail.orEmpty()}")
        }
    }

    private fun extractRouteGeometry(path: AMapNaviPath): NavRouteGeometry {
        val rawSteps = path.steps.orEmpty().map { step ->
            val rawLinks = step.links.orEmpty().map { link ->
                RawNavLink(
                    trafficStatus = link.trafficStatus,
                    coords = link.coords.orEmpty().map { c -> NavPoint(c.latitude, c.longitude) },
                )
            }
            RawNavStep(iconType = step.iconType, links = rawLinks)
        }
        val trafficByLink = HashMap<Int, Int>()
        path.trafficStatuses.orEmpty().forEach { ts ->
            trafficByLink[ts.linkIndex] = ts.status
        }
        val fallback = path.coordList.orEmpty().map { p -> NavPoint(p.latitude, p.longitude) }
        return AmapNavRouteVisuals.buildRouteGeometry(
            steps = rawSteps,
            fallbackCoords = fallback,
            trafficByLinkIndex = trafficByLink,
        )
    }

    private fun publishRouteGeometry(geo: NavRouteGeometry, includeTurnArrow: Boolean) {
        activeGeometry = geo
        overlayRouteRevision += 1
        val arrow = if (includeTurnArrow) {
            AmapNavRouteVisuals.extractTurnArrowPoints(
                geometry = geo,
                curStep = 0,
                curStepRetainDistanceM = 0,
            )
        } else {
            emptyList()
        }
        _mapOverlay.value = NavMapOverlayState(
            routeRevision = overlayRouteRevision,
            routePoints = geo.points,
            trafficIndices = geo.trafficIndices,
            passedVertexIndex = 0f,
            turnArrowPoints = arrow,
        )
    }

    private fun resetDiagLogDedupe() {
        lastLoggedSpeedLimit = SPEED_LIMIT_UNLOGGED
        lastCamLogSig = null
        lastCamLogDistM = null
        lastIcamLogSig = null
        lastIcamLogDistM = null
        loggedNaviStructuredInfo = false
        lastLoggedMatchNaviPath = null
        lastMatchLogAtMs = 0L
        lastLoggedGpsWeak = null
        lastParallelRoadSig = null
    }

    /**
     * Read-only diagnostic probe for callbacks that arrive while AimlessMode cruise is running
     * (`!guideActive && isAimlessRunning`). Never mutates navigation or cruise UI state.
     */
    private fun logCruiseProbeIfAimless(tag: String, detail: String) {
        if (guideActive || !AmapNaviCoordinator.isAimlessRunning) return
        val sig = "$tag:$detail"
        val now = SystemClock.elapsedRealtime()
        if (!shouldLogCruiseProbe(lastCruiseProbeSig, lastCruiseProbeAtMs, sig, now)) return
        lastCruiseProbeSig = sig
        lastCruiseProbeAtMs = now
        NavTrace.log("AMAP_CRUISE_PROBE", "$tag $detail")
    }

    // Implements AMapNaviDriveListener (sub-interface of AMapNaviListener) so AMap SDK 11.3.100
    // delivers road speed-limit section updates (`onUpdateNaviSpeedLimitSection`) alongside
    // standard guidance, lane, and camera callbacks.
    private val naviListener = object : AMapNaviDriveListener {
        override fun onInitNaviFailure() {
            mainHandler.post { _status.value = "导航初始化失败" }
        }

        override fun onInitNaviSuccess() {
            mainHandler.post { _status.value = "导航就绪" }
        }

        override fun onStartNavi(type: Int) {
            NavTrace.log("AMAP_NAV", "onStartNavi type=$type")
        }

        override fun onTrafficStatusUpdate() {
            if (!guideActive) return
            mainHandler.post {
                if (!guideActive) return@post
                val path = runCatching { navi?.naviPath }.getOrNull() ?: return@post
                val refreshed = extractRouteGeometry(path)
                if (refreshed.points.size < 2) return@post
                activeGeometry = refreshed
                overlayRouteRevision += 1
                val pose = _carPose.value
                val prev = _mapOverlay.value.passedVertexIndex
                val passed = AmapNavRouteVisuals.computePassedVertexIndex(
                    geometry = refreshed,
                    curStep = lastCurStep,
                    curLink = lastCurLink,
                    curPoint = lastCurPoint,
                    carLat = if (pose.valid) pose.lat else 0.0,
                    carLng = if (pose.valid) pose.lng else 0.0,
                    previousPassed = prev,
                )
                val arrow = AmapNavRouteVisuals.extractTurnArrowPoints(
                    geometry = refreshed,
                    curStep = lastCurStep,
                    curStepRetainDistanceM = lastStepRetainDistanceM,
                )
                _mapOverlay.value = NavMapOverlayState(
                    routeRevision = overlayRouteRevision,
                    routePoints = refreshed.points,
                    trafficIndices = refreshed.trafficIndices,
                    passedVertexIndex = passed,
                    turnArrowPoints = arrow,
                )
            }
        }

        override fun onLocationChange(location: AMapNaviLocation?) {
            if (!guideActive || location == null) return
            navWakeLock.renewIfDue()
            val coord = location.coord ?: return
            val lat = coord.latitude
            val lng = coord.longitude
            if (!lat.isFinite() || !lng.isFinite() || (lat == 0.0 && lng == 0.0)) return
            val spd = location.speed
            var spdInt = lastLocationSpeedKmh.coerceAtLeast(0)
            if (spd.isFinite() && spd >= 0f) {
                spdInt = spd.toInt()
                lastLocationSpeedKmh = spdInt
                lastLocationSpeedAtMs = System.currentTimeMillis()
                _state.update { it.copy(speedKmh = spdInt) }
            }
            val nowElapsed = SystemClock.elapsedRealtime()
            val matched = location.isMatchNaviPath
            if (shouldLogRouteMatch(lastLoggedMatchNaviPath, lastMatchLogAtMs, matched, nowElapsed)) {
                lastLoggedMatchNaviPath = matched
                lastMatchLogAtMs = nowElapsed
                NavTrace.log(
                    "AMAP_MATCH",
                    formatRouteMatchTrace(
                        matched = matched,
                        locationType = location.locationType,
                        accuracyM = location.accuracy,
                        speedKmh = spdInt,
                        stepIndex = location.curStepIndex,
                        linkIndex = location.curLinkIndex,
                    ),
                )
            }
            val geo = activeGeometry
            var nextPassed = _mapOverlay.value.passedVertexIndex
            if (geo != null && geo.points.size >= 2) {
                nextPassed = AmapNavRouteVisuals.computePassedVertexIndex(
                    geometry = geo,
                    curStep = lastCurStep,
                    curLink = lastCurLink,
                    curPoint = lastCurPoint,
                    carLat = lat,
                    carLng = lng,
                    previousPassed = nextPassed,
                )
                if (kotlin.math.abs(nextPassed - _mapOverlay.value.passedVertexIndex) >= 0.02f) {
                    _mapOverlay.update { it.copy(passedVertexIndex = nextPassed) }
                }
            }
            val routeTangent = geo?.let {
                AmapNavRouteVisuals.computeRouteBearingAt(it.points, vertexIndex = nextPassed)
            }
            val prevPose = _carPose.value
            val resolvedBearing = AmapNavRouteVisuals.resolveNavHeading(
                speedKmh = spd,
                gpsBearing = location.bearing,
                roadBearing = location.roadBearing,
                routeTangentBearing = routeTangent,
                previousBearing = if (prevPose.valid) prevPose.bearing else null,
            )
            _carPose.value = NavCarPose(lat = lat, lng = lng, bearing = resolvedBearing, valid = true)
        }

        override fun onGetNavigationText(type: Int, text: String?) {
            if (!guideActive) {
                if (!text.isNullOrBlank()) {
                    logCruiseProbeIfAimless("tts", "type=$type len=${text.length}")
                }
                return
            }
            handleNativeSpeech(text)
        }

        // AMap SDK 11.3.100 (`core/s.class`) dispatches `onGetNavigationText(String)` and
        // `onGetNavigationText(int, String)` back-to-back for the same utterance; consume only
        // the `(int, String)` overload so native TTS never submits duplicate utterances.
        override fun onGetNavigationText(text: String?) = Unit

        private fun handleNativeSpeech(text: String?) {
            if (!guideActive ||
                !voiceEnabled ||
                voiceSource != VoiceConfig.SOURCE_BAIDU_NATIVE ||
                nativeVoiceMode == VoiceConfig.BAIDU_MODE_MUTE
            ) {
                return
            }
            if (!text.isNullOrBlank()) {
                nativeTtsDispatcher?.submit(text, preempt = false)
            }
        }

        override fun onEndEmulatorNavi() {
            if (!BuildConfig.DEBUG) return
            runOnMain {
                if (!guideActive) return@runOnMain
                NavTrace.log("AMAP_NAV", "onEndEmulatorNavi")
                scheduleArrivalAutoExit()
                _state.update {
                    it.copy(
                        navState = NavState.ARRIVED,
                        arrived = true,
                        speedKmh = 0,
                        speedLimit = null,
                        turn = null,
                        lanes = emptyList(),
                        camera = null,
                    )
                }
                _navInterval.value = CruiseEnforcementSnapshot()
            }
        }

        override fun onArriveDestination() {
            runOnMain {
                if (!guideActive) return@runOnMain
                NavTrace.log("AMAP_NAV", "onArriveDestination")
                scheduleArrivalAutoExit()
                _state.update {
                    it.copy(
                        navState = NavState.ARRIVED,
                        arrived = true,
                        speedLimit = null,
                        turn = null,
                        lanes = emptyList(),
                        camera = null,
                    )
                }
                _navInterval.value = CruiseEnforcementSnapshot()
            }
        }

        // AMap SDK 11.3.100 (`SinkRouteObserver` & `Ae8Control`) ALWAYS dispatches the legacy
        // `int` / `int[]` route callbacks (`what=29` / `what=28`) paired back-to-back with the
        // `AMapCalcRouteResult` overloads (`what=39` / `what=40`). Consume only the
        // `AMapCalcRouteResult` overloads so route geometry extraction, overlay revisions, and
        // `[AMAP_ROUTE]` logs never execute twice for a single plan/reroute event.
        override fun onCalculateRouteFailure(errorInfo: Int) = Unit

        override fun onCalculateRouteFailure(result: AMapCalcRouteResult?) {
            handleRouteFailure(
                code = result?.errorCode ?: -1,
                calcRouteType = result?.calcRouteType ?: -1,
                detail = result?.errorDescription,
            )
        }

        override fun onCalculateRouteSuccess(ids: IntArray?) = Unit

        override fun onCalculateRouteSuccess(result: AMapCalcRouteResult?) {
            handleRouteSuccess(
                ids = result?.routeid,
                calcRouteType = result?.calcRouteType ?: -1,
            )
        }

        override fun onReCalculateRouteForYaw() {
            if (!guideActive) return
            NavTrace.log("AMAP_NAV", "yawRerouteTriggered")
            _state.update { it.copy(navState = NavState.REROUTE, reroute = true) }
        }

        override fun onReCalculateRouteForTrafficJam() {
            if (!guideActive) return
            NavTrace.log("AMAP_NAV", "tmcRerouteTriggered")
        }

        override fun onArrivedWayPoint(wayID: Int) = Unit

        override fun onGpsOpenStatus(enabled: Boolean) = Unit

        override fun onNaviInfoUpdate(naviInfo: NaviInfo?) {
            if (!guideActive || naviInfo == null) return
            navWakeLock.renewIfDue()
            if (!loggedNaviStructuredInfo) {
                loggedNaviStructuredInfo = true
                val naviStructRaw = runCatching { navi?.structuredInfoInNavi }.getOrNull()
                NavTrace.log("AMAP_STRUCT", "navi=${summarizeStructuredInfoJson(naviStructRaw)}")
            }
            val maneuver = AmapMappers.mapIconTypeToManeuver(naviInfo.iconType)
            val nextRoad = naviInfo.nextRoadName.orEmpty().trim()
            val curRoad = naviInfo.currentRoadName.orEmpty().trim()
            val turn = NavTurn(
                distanceM = naviInfo.curStepRetainDistance.coerceAtLeast(0),
                roadName = nextRoad.ifBlank { curRoad },
                maneuver = maneuver,
                nextRoad = nextRoad.takeIf { it.isNotBlank() },
            )
            val remainSec = naviInfo.pathRetainTime.coerceAtLeast(0)
            val remainDist = naviInfo.pathRetainDistance.coerceAtLeast(0)
            val eta = NavEta(
                remainingSec = remainSec,
                distanceM = remainDist,
                arrivalEpoch = System.currentTimeMillis() + remainSec * 1_000L,
            )
            val nowMs = System.currentTimeMillis()
            val resolvedSpeedKmh = resolveNavInfoSpeedKmh(
                naviInfoSpeedKmh = naviInfo.currentSpeed,
                lastLocationSpeedKmh = lastLocationSpeedKmh,
                lastLocationAgeMs = if (lastLocationSpeedAtMs > 0L) nowMs - lastLocationSpeedAtMs else Long.MAX_VALUE,
            )
            lastCurStep = naviInfo.curStep
            lastCurLink = naviInfo.curLink
            lastCurPoint = naviInfo.curPoint
            lastStepRetainDistanceM = naviInfo.curStepRetainDistance.coerceAtLeast(0)
            val geo = activeGeometry
            if (geo != null && geo.points.size >= 2) {
                val pose = _carPose.value
                val passed = AmapNavRouteVisuals.computePassedVertexIndex(
                    geometry = geo,
                    curStep = lastCurStep,
                    curLink = lastCurLink,
                    curPoint = lastCurPoint,
                    carLat = if (pose.valid) pose.lat else 0.0,
                    carLng = if (pose.valid) pose.lng else 0.0,
                    previousPassed = _mapOverlay.value.passedVertexIndex,
                )
                val arrow = AmapNavRouteVisuals.extractTurnArrowPoints(
                    geometry = geo,
                    curStep = lastCurStep,
                    curStepRetainDistanceM = lastStepRetainDistanceM,
                )
                _mapOverlay.update {
                    it.copy(
                        passedVertexIndex = passed,
                        turnArrowPoints = arrow,
                    )
                }
            }
            _state.update { cur ->
                cur.copy(
                    navState = if (cur.arrived) NavState.ARRIVED else NavState.TURN,
                    speedKmh = resolvedSpeedKmh,
                    turn = if (cur.arrived) null else turn,
                    eta = eta,
                    reroute = false,
                )
            }
        }

        override fun updateCameraInfo(infoArray: Array<out AMapNaviCameraInfo>?) {
            val cams = infoArray?.map { c ->
                AmapNavCamera(
                    cameraType = c.cameraType,
                    distanceM = c.cameraDistance,
                    speedLimitKmh = c.cameraSpeed,
                    latitude = c.y,
                    longitude = c.x,
                )
            }.orEmpty()
            val nearest = AmapMappers.selectNearestNavCamera(cams)
            if (!guideActive) {
                if (cams.isNotEmpty()) {
                    logCruiseProbeIfAimless("cam", formatNavCameraTrace(cams, nearest))
                }
                return
            }
            val sig = buildCameraLogSignature(cams, nearest)
            val dist = nearest?.distanceM ?: cams.firstOrNull()?.distanceM
            if (shouldLogCameraUpdate(lastCamLogSig, lastCamLogDistM, sig, dist)) {
                lastCamLogSig = sig
                lastCamLogDistM = dist
                NavTrace.log("AMAP_CAM", formatNavCameraTrace(cams, nearest))
            }
            _state.update { it.copy(camera = nearest) }
        }

        override fun updateIntervalCameraInfo(
            start: AMapNaviCameraInfo?,
            end: AMapNaviCameraInfo?,
            status: Int,
        ) {
            val snapshot = buildNavIntervalSnapshot(
                status = status,
                startSpeedLimit = start?.cameraSpeed,
                endSpeedLimit = end?.cameraSpeed,
                startDistanceM = start?.cameraDistance,
                endRemainDistanceM = end?.intervalRemainDistance,
                endCameraDistanceM = end?.cameraDistance,
                endTotalDistanceM = end?.distance,
                endAverageSpeed = end?.averageSpeed,
                startAverageSpeed = start?.averageSpeed,
            )
            if (!guideActive) {
                if (status != CarEnterCameraStatus.UNKNOWN) {
                    logCruiseProbeIfAimless("icam", formatIntervalCameraTrace(status, snapshot))
                }
                return
            }
            val distM = intervalTraceDistanceM(snapshot)
            val sig = "$status|${snapshot.interval.phase}|${snapshot.intervalSpeedLimit}|${snapshot.intervalAvgVisible}"
            if (shouldLogCameraUpdate(lastIcamLogSig, lastIcamLogDistM, sig, distM)) {
                lastIcamLogSig = sig
                lastIcamLogDistM = distM
                NavTrace.log("AMAP_ICAM", formatIntervalCameraTrace(status, snapshot))
            }
            _navInterval.value = snapshot
        }

        override fun onUpdateNaviSpeedLimitSection(speed: Int) {
            if (!guideActive) {
                logCruiseProbeIfAimless("spdLimit", "raw=$speed")
                return
            }
            val normalized = normalizeRoadSpeedLimit(speed)
            if (lastLoggedSpeedLimit != normalized) {
                lastLoggedSpeedLimit = normalized
                NavTrace.log("AMAP_SPD_LIMIT", "raw=$speed limit=${normalized ?: "null"}")
            }
            _state.update { cur ->
                if (cur.arrived || cur.speedLimit == normalized) cur else cur.copy(speedLimit = normalized)
            }
        }

        override fun onUpdateDriveComfort(comfort: AMapNaviDriveComfort?) = Unit
        override fun onUpdateDriveEvent(event: AMapNaviDriveEvent?) = Unit
        override fun onManeuverInfoUpdate(iconType: Int, iconBitmap: Bitmap?) = Unit
        override fun onNextManeuverInfoUpdate(iconType: Int, iconBitmap: Bitmap?) = Unit

        override fun onServiceAreaUpdate(infoArray: Array<out AMapServiceAreaInfo>?) = Unit
        override fun showCross(aMapNaviCross: AMapNaviCross?) {
            val w = aMapNaviCross?.width ?: -1
            val h = aMapNaviCross?.height ?: -1
            val fmt = aMapNaviCross?.picFormat ?: -1
            val hasBmp = aMapNaviCross?.bitmap != null
            if (!guideActive) {
                logCruiseProbeIfAimless("cross", "real w=$w h=$h fmt=$fmt bmp=$hasBmp")
                return
            }
            NavTrace.log(
                "AMAP_CROSS",
                formatRealCrossTrace(
                    width = w,
                    height = h,
                    picFormat = fmt,
                    hasBitmap = hasBmp,
                    step = lastCurStep,
                    remainM = lastStepRetainDistanceM,
                ),
            )
            _crossProbe.update { cur ->
                cur.copy(
                    activeKind = "real",
                    realShowCount = cur.realShowCount + 1,
                    lastRealWidth = w.coerceAtLeast(0),
                    lastRealHeight = h.coerceAtLeast(0),
                    lastRealFormat = fmt,
                    lastEvent = "show:real",
                )
            }
        }

        override fun hideCross() {
            if (!guideActive) return
            NavTrace.log("AMAP_CROSS", "hide kind=real step=$lastCurStep remainM=$lastStepRetainDistanceM")
            _crossProbe.update { cur ->
                cur.copy(
                    activeKind = if (cur.activeKind == "real") "none" else cur.activeKind,
                    lastEvent = "hide:real",
                )
            }
        }

        override fun showModeCross(aMapModelCross: AMapModelCross?) {
            val buf = aMapModelCross?.picBuf1
            val bytes = buf?.size ?: -1
            val hdr = extractHeaderHex(buf)
            if (!guideActive) {
                logCruiseProbeIfAimless("cross", "model bytes=$bytes hdr=$hdr")
                return
            }
            NavTrace.log(
                "AMAP_CROSS",
                formatModelCrossTrace(
                    bytes = bytes,
                    headerHex = hdr,
                    step = lastCurStep,
                    remainM = lastStepRetainDistanceM,
                ),
            )
            _crossProbe.update { cur ->
                cur.copy(
                    activeKind = "model",
                    modelShowCount = cur.modelShowCount + 1,
                    lastModelBytes = bytes.coerceAtLeast(0),
                    lastEvent = "show:model",
                )
            }
        }

        override fun hideModeCross() {
            if (!guideActive) return
            NavTrace.log("AMAP_CROSS", "hide kind=model step=$lastCurStep remainM=$lastStepRetainDistanceM")
            _crossProbe.update { cur ->
                cur.copy(
                    activeKind = if (cur.activeKind == "model") "none" else cur.activeKind,
                    lastEvent = "hide:model",
                )
            }
        }

        // AMap SDK 11.3.100 (`SinkGuideObserver.b(LaneInfo)`) ALWAYS dispatches
        // `showLaneInfo(AMapLaneInfo)` FIRST (with full `laneCount` / `backgroundLane` /
        // `frontLane`) and immediately follows with this deprecated 3-arg overload whose array
        // items are legacy shells (`laneCount == 0`, `backgroundLane == null`, `frontLane == null`).
        // Ignore the deprecated overload so it never overwrites valid structured lanes with emptyList().
        override fun showLaneInfo(
            laneInfos: Array<out AMapLaneInfo>?,
            laneBackgroundInfo: ByteArray?,
            laneRecommendedInfo: ByteArray?,
        ) = Unit

        override fun showLaneInfo(laneInfo: AMapLaneInfo?) {
            if (!guideActive) {
                if (laneInfo != null && laneInfo.laneCount > 0) {
                    logCruiseProbeIfAimless(
                        "lane",
                        "count=${laneInfo.laneCount} bg=${laneInfo.backgroundLane?.joinToString(",")}",
                    )
                }
                return
            }
            if (laneInfo == null) {
                _state.update { it.copy(lanes = emptyList()) }
                return
            }
            val mapped = AmapMappers.mapAmapLanes(
                laneCount = laneInfo.laneCount,
                backgroundLane = laneInfo.backgroundLane,
                frontLane = laneInfo.frontLane,
            )
            NavTrace.log(
                "AMAP_LANE",
                "count=${laneInfo.laneCount} bg=${laneInfo.backgroundLane?.joinToString(",")} " +
                    "fg=${laneInfo.frontLane?.joinToString(",")} -> mapped=${mapped.size} " +
                    "rec=${mapped.count { it.recommended }}",
            )
            _state.update { it.copy(lanes = mapped) }
        }

        override fun hideLaneInfo() {
            if (!guideActive) return
            NavTrace.log("AMAP_LANE", "hide")
            _state.update { it.copy(lanes = emptyList()) }
        }

        override fun notifyParallelRoad(parallelRoadType: Int) = Unit
        override fun OnUpdateTrafficFacility(infos: Array<out AMapNaviTrafficFacilityInfo>?) = Unit
        override fun OnUpdateTrafficFacility(info: AMapNaviTrafficFacilityInfo?) = Unit
        override fun updateAimlessModeStatistics(stat: AimLessModeStat?) = Unit
        override fun updateAimlessModeCongestionInfo(info: AimLessModeCongestionInfo?) = Unit
        override fun onPlayRing(type: Int) = Unit
        override fun onNaviRouteNotify(notifyData: AMapNaviRouteNotifyData?) {
            if (!guideActive || notifyData == null) return
            NavTrace.log(
                "AMAP_NOTIFY",
                formatRouteNotifyTrace(
                    notifyType = notifyData.notifyType,
                    success = notifyData.isSuccess,
                    distanceM = notifyData.distance,
                ),
            )
        }

        override fun onGpsSignalWeak(isWeak: Boolean) {
            if (!guideActive) return
            if (lastLoggedGpsWeak != isWeak) {
                lastLoggedGpsWeak = isWeak
                NavTrace.log("AMAP_NAV", "gpsWeak=$isWeak")
            }
        }
    }

    // Observational-only parallel/elevated road status logger (no UI switching button), giving
    // exact visibility into main/side and elevated/under-bridge road matching during off-route checks.
    private val parallelRoadListener = ParallelRoadListener { status: AMapNaviParallelRoadStatus? ->
        if (!guideActive || status == null) return@ParallelRoadListener
        val sig = formatParallelRoadTrace(
            mainSideFlag = status.getmParallelRoadStatusFlag(),
            elevatedFlag = status.getmElevatedRoadStatusFlag(),
            status = status.status,
        )
        if (lastParallelRoadSig != sig) {
            lastParallelRoadSig = sig
            NavTrace.log("AMAP_PARALLEL", sig)
        }
    }

    companion object {
        private const val TAG = "VeloraAmapNav"
        /** Official AMap multi-route default: avoid congestion + up to 3 alternative corridors. */
        internal const val DEFAULT_MULTI_ROUTE_STRATEGY =
            PathPlanningStrategy.DRIVING_MULTIPLE_ROUTES_AVOID_CONGESTION
        const val DEFAULT_EMULATOR_SPEED_KMH = 80
        const val EMULATOR_MIN_SPEED_KMH = 30
        const val EMULATOR_MAX_SPEED_KMH = 150
        internal const val PLAN_TIMEOUT_MS = 15_000L
        internal const val LOCATION_SPEED_FRESH_MS = 2_500L
        /** Minimum banner display delay after arrival when TTS is muted or finishes quickly. */
        internal const val ARRIVAL_AUTO_EXIT_DELAY_MS = 4_000L
        /** Short calm buffer after arrival TTS finishes speaking before returning to the main map. */
        internal const val ARRIVAL_POST_TTS_HOLD_MS = 1_500L
        /** Hard upper bound so offline / slow MiMo TTS never leaves navigation stuck in ARRIVED. */
        internal const val ARRIVAL_AUTO_EXIT_MAX_WAIT_MS = 10_000L
        private const val ARRIVE_CUE_KEY = "arrive"
        private const val SPEED_LIMIT_UNLOGGED = Int.MIN_VALUE
        internal const val CAMERA_LOG_DISTANCE_STEP_M = 50
        internal const val CRUISE_PROBE_MIN_INTERVAL_MS = 10_000L
        internal const val UNMATCHED_LOG_MIN_INTERVAL_MS = 10_000L
        private const val MAX_RAW_CAMERA_LOG_ITEMS = 6
        private const val MAX_STRUCTURED_SUMMARY_CHARS = 280
        private val SENSITIVE_STRUCT_KEY_REGEX = Regex(
            "(lat|lon|lng|coord|point|poly|shape|geo|loc|token|key|secret|pass|uid|device|imei|oaid|adiu)",
            RegexOption.IGNORE_CASE,
        )
        private val COORD_DECIMAL_REGEX = Regex("-?\\d{1,3}\\.\\d{3,}")

        /**
         * Resolves the underlying AMap SDK [BroadcastMode].
         *
         * Built-in SDK audio is always disabled via `setUseInnerVoice(false, true)`, and
         * [handleNativeSpeech] independently gates native speech by [voiceEnabled], [voiceSource],
         * and [nativeVoiceMode]. Keeping the native engine on [BroadcastMode.DETAIL] for compact
         * voice / muted states avoids `BroadcastMode.MUTE` potentially suppressing C++ speed-limit
         * section or electronic-eye guidance events, while still honoring [BroadcastMode.CONCISE]
         * when native concise/warning speech is selected.
         */
        internal fun resolveSdkBroadcastMode(
            voiceEnabled: Boolean,
            voiceSource: String,
            nativeVoiceMode: String,
        ): Int = if (
            voiceEnabled &&
            voiceSource == VoiceConfig.SOURCE_BAIDU_NATIVE &&
            (nativeVoiceMode == VoiceConfig.BAIDU_MODE_CONCISE ||
                nativeVoiceMode == VoiceConfig.BAIDU_MODE_WARNING)
        ) {
            BroadcastMode.CONCISE
        } else {
            BroadcastMode.DETAIL
        }

        internal fun shouldLogCruiseProbe(
            prevSig: String?,
            prevAtMs: Long,
            nextSig: String,
            nowMs: Long,
            minIntervalMs: Long = CRUISE_PROBE_MIN_INTERVAL_MS,
        ): Boolean = prevSig == null || prevSig != nextSig || (nowMs - prevAtMs) >= minIntervalMs

        /**
         * Resolves which route index in [orderedIds] should be published on `onCalculateRouteSuccess`:
         *  - Preview planning (`!guideActive`): always selects index `0` (primary candidate).
         *  - Live reroute during active navigation (`guideActive`): honors the SDK engine's
         *    active main path ([engineMainRouteId]) when present in [orderedIds], falling back to `0`.
         */
        internal fun resolveActiveRouteIndex(
            guideActive: Boolean,
            orderedIds: List<Int>,
            engineMainRouteId: Int?,
        ): Int {
            if (!guideActive || engineMainRouteId == null || orderedIds.isEmpty()) return 0
            val idx = orderedIds.indexOf(engineMainRouteId)
            return if (idx >= 0) idx else 0
        }

        /**
         * Logs route-matching status (`AMapNaviLocation.isMatchNaviPath`) strictly on state
         * transitions (`null -> *`, `true <-> false`), plus a 10 s heartbeat only while off-route
         * (`matched == false`) so normal matched driving emits a single line per session.
         */
        internal fun shouldLogRouteMatch(
            prevMatched: Boolean?,
            prevAtMs: Long,
            matched: Boolean,
            nowMs: Long,
            unmatchedMinIntervalMs: Long = UNMATCHED_LOG_MIN_INTERVAL_MS,
        ): Boolean {
            if (prevMatched == null || prevMatched != matched) return true
            return !matched && (nowMs - prevAtMs) >= unmatchedMinIntervalMs
        }

        /** Coordinate-free trace of SDK route-matching & GPS quality (`AMapNaviLocation`). */
        internal fun formatRouteMatchTrace(
            matched: Boolean,
            locationType: Int,
            accuracyM: Float,
            speedKmh: Int,
            stepIndex: Int,
            linkIndex: Int,
        ): String {
            val accInt = if (accuracyM.isFinite() && accuracyM >= 0f) accuracyM.toInt() else -1
            return "matched=$matched locType=$locationType acc=${accInt}m spd=$speedKmh step=$stepIndex link=$linkIndex"
        }

        /** Coordinate-free, road-name-free trace of `AMapNaviRouteNotifyData`. */
        internal fun formatRouteNotifyTrace(
            notifyType: Int,
            success: Boolean,
            distanceM: Int,
        ): String = "type=$notifyType ok=$success dist=${distanceM}m"

        /** Compact trace of main/side and elevated/under-bridge flags (`AMapNaviParallelRoadStatus`). */
        internal fun formatParallelRoadTrace(
            mainSideFlag: Int,
            elevatedFlag: Int,
            status: Int,
        ): String = "mainSide=$mainSideFlag elevated=$elevatedFlag status=$status"

        /**
         * Produces a compact, coordinate-free, secret-free structural summary of AMap's
         * `getStructuredInfoInRoute()` / `getStructuredInfoInNavi()` JSON payload for diagnostics.
         */
        internal fun summarizeStructuredInfoJson(
            raw: String?,
            maxChars: Int = MAX_STRUCTURED_SUMMARY_CHARS,
        ): String {
            if (raw == null) return "null"
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return "empty"
            val summary = runCatching {
                val parser = RedactingJsonSummarizer(trimmed)
                val parsed = parser.summarizeValue(depth = 0, keyHint = null)
                "len=${trimmed.length} $parsed"
            }.getOrElse {
                "len=${trimmed.length} unparsed"
            }
            val redacted = SecretRedaction.redact(summary)
                .replace(COORD_DECIMAL_REGEX, "<num>")
            return if (redacted.length > maxChars) {
                redacted.take(maxChars - 3) + "..."
            } else {
                redacted
            }
        }

        private class RedactingJsonSummarizer(private val src: String) {
            private var i = 0

            fun summarizeValue(depth: Int, keyHint: String?): String {
                skipWs()
                if (i >= src.length) return "eof"
                return when (src[i]) {
                    '{' -> summarizeObject(depth)
                    '[' -> summarizeArray(depth, keyHint)
                    '"' -> summarizeString(readString(), keyHint)
                    't', 'f' -> readLiteral()
                    'n' -> readLiteral()
                    else -> summarizeNumber(readLiteral(), keyHint)
                }
            }

            private fun summarizeObject(depth: Int): String {
                i++ // '{'
                skipWs()
                if (i < src.length && src[i] == '}') {
                    i++
                    return "{}"
                }
                val parts = mutableListOf<String>()
                var totalKeys = 0
                while (i < src.length) {
                    skipWs()
                    if (i >= src.length || src[i] == '}') {
                        if (i < src.length) i++
                        break
                    }
                    val key = if (src[i] == '"') readString() else readLiteral()
                    skipWs()
                    if (i < src.length && src[i] == ':') i++
                    totalKeys++
                    val sensitive = SENSITIVE_STRUCT_KEY_REGEX.containsMatchIn(key)
                    val valueSummary = if (sensitive || depth >= 2) {
                        skipValue()
                        if (sensitive) "<redacted>" else "<nested>"
                    } else {
                        summarizeValue(depth + 1, key)
                    }
                    if (parts.size < 10) {
                        parts += "$key=$valueSummary"
                    }
                    skipWs()
                    if (i < src.length && src[i] == ',') {
                        i++
                    } else if (i < src.length && src[i] == '}') {
                        i++
                        break
                    } else {
                        break
                    }
                }
                if (totalKeys > parts.size) {
                    parts += "+${totalKeys - parts.size}"
                }
                return "{${parts.joinToString(",")}}"
            }

            private fun summarizeArray(depth: Int, keyHint: String?): String {
                i++ // '['
                skipWs()
                if (i < src.length && src[i] == ']') {
                    i++
                    return "[]"
                }
                var count = 0
                var firstSummary: String? = null
                val sensitive = keyHint != null && SENSITIVE_STRUCT_KEY_REGEX.containsMatchIn(keyHint)
                while (i < src.length) {
                    skipWs()
                    if (i >= src.length || src[i] == ']') {
                        if (i < src.length) i++
                        break
                    }
                    if (count == 0 && !sensitive && depth < 2) {
                        firstSummary = summarizeValue(depth + 1, keyHint)
                    } else {
                        skipValue()
                    }
                    count++
                    skipWs()
                    if (i < src.length && src[i] == ',') {
                        i++
                    } else if (i < src.length && src[i] == ']') {
                        i++
                        break
                    } else {
                        break
                    }
                }
                return if (firstSummary != null) "[$count:$firstSummary]" else "[$count]"
            }

            private fun skipValue() {
                skipWs()
                if (i >= src.length) return
                when (src[i]) {
                    '{' -> {
                        var brace = 0
                        while (i < src.length) {
                            when (src[i]) {
                                '"' -> readString()
                                '{' -> {
                                    brace++
                                    i++
                                }
                                '}' -> {
                                    brace--
                                    i++
                                    if (brace <= 0) return
                                }
                                else -> i++
                            }
                        }
                    }
                    '[' -> {
                        var bracket = 0
                        while (i < src.length) {
                            when (src[i]) {
                                '"' -> readString()
                                '[' -> {
                                    bracket++
                                    i++
                                }
                                ']' -> {
                                    bracket--
                                    i++
                                    if (bracket <= 0) return
                                }
                                else -> i++
                            }
                        }
                    }
                    '"' -> readString()
                    else -> readLiteral()
                }
            }

            private fun readString(): String {
                if (i >= src.length || src[i] != '"') return ""
                i++ // opening '"'
                val sb = StringBuilder()
                while (i < src.length) {
                    val ch = src[i++]
                    when (ch) {
                        '\\' -> if (i < src.length) {
                            val esc = src[i++]
                            if (esc == 'u' && i + 4 <= src.length) {
                                val code = src.substring(i, i + 4).toIntOrNull(16)
                                if (code != null) {
                                    sb.append(code.toChar())
                                    i += 4
                                }
                            } else {
                                sb.append(esc)
                            }
                        }
                        '"' -> break
                        else -> sb.append(ch)
                    }
                }
                return sb.toString()
            }

            private fun readLiteral(): String {
                val start = i
                while (i < src.length && src[i] !in charArrayOf(',', '}', ']', ':', ' ', '\t', '\r', '\n')) {
                    i++
                }
                return src.substring(start, i)
            }

            private fun summarizeString(value: String, keyHint: String?): String {
                if (value.isEmpty()) return "\"\""
                if (keyHint != null && SENSITIVE_STRUCT_KEY_REGEX.containsMatchIn(keyHint)) {
                    return "<redacted>"
                }
                if (COORD_DECIMAL_REGEX.containsMatchIn(value)) {
                    return "<coord-str>"
                }
                return "<str(${value.length})>"
            }

            private fun summarizeNumber(token: String, keyHint: String?): String {
                if (keyHint != null && SENSITIVE_STRUCT_KEY_REGEX.containsMatchIn(keyHint)) {
                    return "<redacted>"
                }
                if (token.contains('.') || token.contains('e') || token.contains('E')) {
                    return "<num>"
                }
                val intVal = token.toLongOrNull() ?: return "<num>"
                return if (intVal in -1000L..999_999L) token else "<int>"
            }

            private fun skipWs() {
                while (i < src.length && src[i].isWhitespace()) i++
            }
        }

        /**
         * Normalizes AMap `AMapNaviDriveListener.onUpdateNaviSpeedLimitSection(speed)`:
         * positive km/h is exposed strictly as informational current-road limit; 0 or negative
         * hides the road-limit card ("unknown -> hidden").
         */
        internal fun normalizeRoadSpeedLimit(rawSpeedKmh: Int): Int? =
            rawSpeedKmh.takeIf { it > 0 }

        /**
         * Redacted summary of `AMapNaviPath.allCameras` (counts only, zero coordinates) for
         * `[AMAP_ROUTE]` diagnostics.
         */
        internal fun summarizeRouteCameras(cameras: List<AmapNavCamera>): String {
            if (cameras.isEmpty()) return "cams=0"
            var speedCount = 0
            var intervalCount = 0
            var otherCount = 0
            for (cam in cameras) {
                val mapped = AmapMappers.mapNavCameraType(cam.cameraType)
                when {
                    mapped == CameraType.INTERVAL -> intervalCount++
                    mapped.isSpeedEnforcement || cam.speedLimitKmh > 0 -> speedCount++
                    else -> otherCount++
                }
            }
            return "cams=${cameras.size}(spd=$speedCount,iv=$intervalCount,oth=$otherCount)"
        }

        internal fun buildCameraLogSignature(
            raw: List<AmapNavCamera>,
            selected: NavCamera?,
        ): String {
            val rawSig = raw.take(MAX_RAW_CAMERA_LOG_ITEMS)
                .joinToString(",") { "${it.cameraType}:${it.speedLimitKmh}" }
            val selSig = selected?.let { "${it.type}/${it.limit ?: "-"}" } ?: "none"
            return "${raw.size}|$rawSig|$selSig"
        }

        /**
         * Redacted `[AMAP_CAM]` trace line containing raw SDK `type:dist:spd` tuples (no
         * coordinates) and the mapped selection result.
         */
        internal fun formatNavCameraTrace(
            raw: List<AmapNavCamera>,
            selected: NavCamera?,
        ): String {
            val shown = raw.take(MAX_RAW_CAMERA_LOG_ITEMS)
                .joinToString(",") { "${it.cameraType}:${it.distanceM}:${it.speedLimitKmh}" }
            val overflow = if (raw.size > MAX_RAW_CAMERA_LOG_ITEMS) ",+${raw.size - MAX_RAW_CAMERA_LOG_ITEMS}" else ""
            val sel = selected?.let { "${it.type}/${it.distanceM}m/${it.limit ?: "-"}" } ?: "none"
            return "raw=[$shown$overflow] -> sel=$sel"
        }

        internal fun intervalTraceDistanceM(snapshot: CruiseEnforcementSnapshot): Int = when (snapshot.interval.phase) {
            IntervalPhase.APPROACH -> snapshot.interval.distanceToStartM.toInt()
            IntervalPhase.INSIDE -> snapshot.interval.remainingM.toInt()
            IntervalPhase.NONE -> 0
        }

        internal fun formatIntervalCameraTrace(
            status: Int,
            snapshot: CruiseEnforcementSnapshot,
        ): String = "status=$status phase=${snapshot.interval.phase} " +
            "lim=${snapshot.intervalSpeedLimit ?: "-"} " +
            "dist=${intervalTraceDistanceM(snapshot)}m " +
            "avg=${snapshot.interval.avgKmh.toInt()} vis=${snapshot.intervalAvgVisible}"

        internal fun shouldLogCameraUpdate(
            prevSig: String?,
            prevDistM: Int?,
            nextSig: String,
            nextDistM: Int?,
            distanceStepM: Int = CAMERA_LOG_DISTANCE_STEP_M,
        ): Boolean {
            if (prevSig == null || prevSig != nextSig) return true
            if (prevDistM == null || nextDistM == null) return prevDistM != nextDistM
            return kotlin.math.abs(nextDistM - prevDistM) >= distanceStepM
        }

        internal fun shouldAutoExitAfterArrival(
            guideActive: Boolean,
            active: Boolean,
            arrived: Boolean,
        ): Boolean = guideActive && active && arrived

        internal fun resolveInitialArrivalAutoExitDelayMs(
            expectCompactArrivalTts: Boolean,
        ): Long = if (expectCompactArrivalTts) {
            ARRIVAL_AUTO_EXIT_MAX_WAIT_MS
        } else {
            ARRIVAL_AUTO_EXIT_DELAY_MS
        }

        internal fun resolvePostArrivalTtsDelayMs(
            elapsedSinceArrivalMs: Long,
            minBannerStayMs: Long = ARRIVAL_AUTO_EXIT_DELAY_MS,
            postTtsHoldMs: Long = ARRIVAL_POST_TTS_HOLD_MS,
            maxWaitMs: Long = ARRIVAL_AUTO_EXIT_MAX_WAIT_MS,
        ): Long {
            val elapsed = elapsedSinceArrivalMs.coerceAtLeast(0L)
            val desired = maxOf(postTtsHoldMs, minBannerStayMs - elapsed)
            val remainingBudget = (maxWaitMs - elapsed).coerceAtLeast(0L)
            return minOf(desired, remainingBudget)
        }

        internal fun shouldDeferArrivalAutoExitForNativeTts(
            voiceSource: String,
            nativeTtsPlaying: Boolean,
            elapsedSinceArrivalMs: Long,
            maxWaitMs: Long = ARRIVAL_AUTO_EXIT_MAX_WAIT_MS,
        ): Boolean = voiceSource == VoiceConfig.SOURCE_BAIDU_NATIVE &&
            nativeTtsPlaying &&
            elapsedSinceArrivalMs < maxWaitMs
        private const val EXPECTED_POI_TOLERANCE_M = 80.0
        private const val SNAPPED_ENDPOINT_TOLERANCE_M = 1_500.0

        internal fun clampEmulatorSpeed(speedKmh: Int): Int =
            speedKmh.coerceIn(EMULATOR_MIN_SPEED_KMH, EMULATOR_MAX_SPEED_KMH)

        internal data class NaviStartPlan(
            val naviType: Int,
            val emulatorSpeedKmh: Int?,
        )

        /**
         * Defensive Release gate: emulator navigation is strictly impossible when [debugBuild]
         * is false, regardless of caller flags.
         */
        internal fun resolveNaviStartPlan(
            debugBuild: Boolean,
            emulatorRequested: Boolean,
            requestedSpeedKmh: Int,
        ): NaviStartPlan = if (debugBuild && emulatorRequested) {
            NaviStartPlan(
                naviType = NaviType.EMULATOR,
                emulatorSpeedKmh = clampEmulatorSpeed(requestedSpeedKmh),
            )
        } else {
            NaviStartPlan(
                naviType = NaviType.GPS,
                emulatorSpeedKmh = null,
            )
        }

        /**
         * Maps navigation state into deduplicated compact voice cues keyed strictly by `cue.key`.
         *
         * Filtering by `cue?.key` before `collectLatest` guarantees 1 Hz distance ticks within the
         * same announcement bucket (e.g. 498 m -> 485 m -> 472 m) never cancel an in-flight async
         * TTS request, while resetting cleanly to `null` when navigation stops.
         */
        internal fun compactVoiceCueFlow(
            state: Flow<NavUiState>,
            isGuideActive: () -> Boolean,
        ): Flow<NavVoiceCue?> = state
            .map { nav -> if (isGuideActive()) navVoiceCue(nav) else null }
            .distinctUntilChangedBy { it?.key }

        /**
         * Prevents shared-singleton `AMapNavi` route-calculation callbacks from cross-wiring
         * into an idle [AmapNavSource] instance or delivering superseded/cancelled plans.
         */
        internal fun shouldConsumeRouteCallback(
            planInFlight: Boolean,
            guideActive: Boolean,
            planTokenCurrent: Boolean = true,
        ): Boolean = guideActive || (planInFlight && planTokenCurrent)

        /**
         * Checks whether a returned `AMapNaviPath` matches the currently active plan destination
         * so a late SDK callback for destination A cannot overwrite destination B's preview.
         */
        internal fun matchesPlannedDestination(
            expectedEnd: NavPoint?,
            expectedUid: String,
            actualEndPoiCoord: NavPoint?,
            actualEndPoiUid: String?,
            actualEndPoint: NavPoint?,
        ): Boolean {
            val expUid = expectedUid.trim()
            val actUid = actualEndPoiUid.orEmpty().trim()
            if (expUid.isNotEmpty() && actUid.isNotEmpty()) {
                return expUid == actUid
            }
            if (expectedEnd == null) return true
            if (actualEndPoiCoord != null &&
                actualEndPoiCoord.lat.isFinite() && actualEndPoiCoord.lng.isFinite() &&
                (actualEndPoiCoord.lat != 0.0 || actualEndPoiCoord.lng != 0.0)
            ) {
                return haversineMeters(
                    expectedEnd.lat,
                    expectedEnd.lng,
                    actualEndPoiCoord.lat,
                    actualEndPoiCoord.lng,
                ) <= EXPECTED_POI_TOLERANCE_M
            }
            if (actualEndPoint != null &&
                actualEndPoint.lat.isFinite() && actualEndPoint.lng.isFinite() &&
                (actualEndPoint.lat != 0.0 || actualEndPoint.lng != 0.0)
            ) {
                return haversineMeters(
                    expectedEnd.lat,
                    expectedEnd.lng,
                    actualEndPoint.lat,
                    actualEndPoint.lng,
                ) <= SNAPPED_ENDPOINT_TOLERANCE_M
            }
            return true
        }

        /**
         * Resolves HUD speed on `onNaviInfoUpdate` so stopped vehicles cleanly zero out to 0 km/h
         * instead of freezing on the last non-zero speed, while shielding against a transient 0
         * when `onLocationChange` just reported movement within [LOCATION_SPEED_FRESH_MS].
         */
        internal fun resolveNavInfoSpeedKmh(
            naviInfoSpeedKmh: Int,
            lastLocationSpeedKmh: Int,
            lastLocationAgeMs: Long,
        ): Int {
            if (naviInfoSpeedKmh > 0) return naviInfoSpeedKmh
            val freshLoc = lastLocationAgeMs in 0L..LOCATION_SPEED_FRESH_MS
            if (naviInfoSpeedKmh == 0) {
                return if (freshLoc && lastLocationSpeedKmh > 0) lastLocationSpeedKmh else 0
            }
            return if (freshLoc && lastLocationSpeedKmh >= 0) lastLocationSpeedKmh else 0
        }

        /**
         * Pure mapper for AMap `updateIntervalCameraInfo`.
         *
         * Note: `AMapNaviCameraInfo` does not expose a speed-coverage ratio field (verified via
         * javap on SDK 11.3.100), so `intervalAvgVisible` is gated on `avg > 0.0` (an explicit
         * SDK exception documented in `DECISIONS_AND_BOUNDARIES.md` D-10).
         */
        internal fun buildNavIntervalSnapshot(
            status: Int,
            startSpeedLimit: Int?,
            endSpeedLimit: Int?,
            startDistanceM: Int?,
            endRemainDistanceM: Int?,
            endCameraDistanceM: Int?,
            endTotalDistanceM: Int?,
            endAverageSpeed: Int?,
            startAverageSpeed: Int?,
        ): CruiseEnforcementSnapshot {
            val limit = startSpeedLimit?.takeIf { it > 0 } ?: endSpeedLimit?.takeIf { it > 0 }
            return when (status) {
                CarEnterCameraStatus.UNENTER -> {
                    val dist = (startDistanceM ?: 0).coerceAtLeast(0).toDouble()
                    CruiseEnforcementSnapshot(
                        interval = IntervalSnapshot(
                            phase = IntervalPhase.APPROACH,
                            distanceToStartM = dist,
                        ),
                        intervalSpeedLimit = limit,
                        intervalAvgVisible = false,
                    )
                }
                CarEnterCameraStatus.ENTER -> {
                    val remain = (endRemainDistanceM?.takeIf { it > 0 }
                        ?: endCameraDistanceM ?: 0).coerceAtLeast(0).toDouble()
                    val avg = (endAverageSpeed ?: startAverageSpeed ?: 0).coerceAtLeast(0).toDouble()
                    val total = (endTotalDistanceM ?: 0).coerceAtLeast(remain.toInt()).toDouble()
                    val effectiveLen = total.coerceAtLeast(remain)
                    CruiseEnforcementSnapshot(
                        interval = IntervalSnapshot(
                            phase = IntervalPhase.INSIDE,
                            avgKmh = avg,
                            lengthM = effectiveLen,
                            traveledM = (effectiveLen - remain).coerceAtLeast(0.0),
                        ),
                        intervalSpeedLimit = limit,
                        intervalAvgVisible = avg > 0.0,
                    )
                }
                else -> CruiseEnforcementSnapshot()
            }
        }

        internal fun extractHeaderHex(buf: ByteArray?, maxBytes: Int = 4): String {
            if (buf == null || buf.isEmpty() || maxBytes <= 0) return "none"
            val count = minOf(buf.size, maxBytes)
            val sb = StringBuilder(count * 2)
            for (i in 0 until count) {
                val v = buf[i].toInt() and 0xFF
                sb.append("0123456789abcdef"[v ushr 4])
                sb.append("0123456789abcdef"[v and 0x0F])
            }
            return sb.toString()
        }

        internal fun formatModelCrossTrace(
            bytes: Int,
            headerHex: String,
            step: Int,
            remainM: Int,
        ): String = "show kind=model bytes=$bytes hdr=$headerHex step=$step remainM=$remainM"

        internal fun formatRealCrossTrace(
            width: Int,
            height: Int,
            picFormat: Int,
            hasBitmap: Boolean,
            step: Int,
            remainM: Int,
        ): String = "show kind=real w=$width h=$height fmt=$picFormat bmp=$hasBitmap step=$step remainM=$remainM"

        private fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLng = Math.toRadians(lng2 - lng1)
            val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
                kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
                kotlin.math.sin(dLng / 2) * kotlin.math.sin(dLng / 2)
            return 2 * r * kotlin.math.asin(kotlin.math.min(1.0, kotlin.math.sqrt(a)))
        }
    }
}
