package com.zouhu.speedlimit.data.nav

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.amap.api.navi.AMapNavi
import com.amap.api.navi.AMapNaviListener
import com.amap.api.navi.enums.BroadcastMode
import com.amap.api.navi.enums.CarEnterCameraStatus
import com.amap.api.navi.enums.NaviType
import com.amap.api.navi.enums.PathPlanningStrategy
import com.amap.api.navi.model.AMapCalcRouteResult
import com.amap.api.navi.model.AMapLaneInfo
import com.amap.api.navi.model.AMapModelCross
import com.amap.api.navi.model.AMapNaviCameraInfo
import com.amap.api.navi.model.AMapNaviCross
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
import com.zouhu.speedlimit.data.tts.NativeTtsDispatcher
import com.zouhu.speedlimit.data.tts.NavSpeaker
import com.zouhu.speedlimit.data.tts.NavVoiceCue
import com.zouhu.speedlimit.data.tts.VoiceConfig
import com.zouhu.speedlimit.data.tts.navVoiceCue
import com.zouhu.speedlimit.domain.engine.CruiseEnforcementSnapshot
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.IntervalSnapshot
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Headless AMap navigation source.
 *
 * Uses [AMapNavi] strictly for route planning, turn-by-turn guidance callbacks, structured
 * lanes (`AMapLaneInfo`), native speed/interval cameras (`updateCameraInfo` /
 * `updateIntervalCameraInfo`), and speech text (`onGetNavigationText` -> MiMo `TtsPlayer`),
 * while our own persistent AMap `TextureMapView` + Compose `NavHud` render the map and UI.
 */
class AmapNavSource : NavSource {
    data class RouteTab(val label: String, val lengthM: Int, val timeSec: Int, val lights: Int)

    data class NavCarPose(
        val lat: Double = 0.0,
        val lng: Double = 0.0,
        val bearing: Float = 0f,
        val valid: Boolean = false,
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

    private val mainHandler = Handler(Looper.getMainLooper())
    private val voiceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var voiceJob: Job? = null
    private var nativeTtsDispatcher: NativeTtsDispatcher? = null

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
    private var planGeneration = 0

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
            instance.setUseInnerVoice(false, true)
            instance.setCameraInfoUpdateEnabled(true)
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
            runCatching { speaker?.stop() }
        }
        navi?.let { applyBroadcastMode(it) }
    }

    private fun applyBroadcastMode(instance: AMapNavi) {
        val mode = when {
            !voiceEnabled || voiceSource != VoiceConfig.SOURCE_BAIDU_NATIVE -> BroadcastMode.MUTE
            nativeVoiceMode == VoiceConfig.BAIDU_MODE_MUTE -> BroadcastMode.MUTE
            nativeVoiceMode == VoiceConfig.BAIDU_MODE_CONCISE ||
                nativeVoiceMode == VoiceConfig.BAIDU_MODE_WARNING -> BroadcastMode.CONCISE
            else -> BroadcastMode.DETAIL
        }
        runCatching {
            instance.setUseInnerVoice(false, true)
            instance.setBroadcastMode(mode)
        }
    }

    fun attachVoice(speaker: NavSpeaker, enabled: () -> Boolean) {
        this.speaker = speaker
        voiceJob?.cancel()
        nativeTtsDispatcher?.close()
        nativeTtsDispatcher = NativeTtsDispatcher(
            scope = voiceScope,
            onSpeakAndWait = { text -> speaker.speakAndWait(text, enabled()) },
            onStopCurrent = { runCatching { speaker.stop() } },
            onBeep = {},
        )
        voiceJob = voiceScope.launch {
            // Dedupe strictly by `cue?.key` BEFORE `collectLatest` (mirroring BaiduNavSource):
            // 1 Hz `onNaviInfoUpdate` distance ticks inside the same announcement band
            // (e.g. 498 m -> 485 m -> 472 m) share the same `cue.key` and must NOT cancel an
            // in-flight MiMo TTS HTTPS synthesis inside `collectLatest`.
            compactVoiceCueFlow(_state) { guideActive }
                .collectLatest { cue ->
                    if (cue == null) return@collectLatest
                    if (!guideActive || !enabled() || voiceSource != VoiceConfig.SOURCE_COMPACT) {
                        return@collectLatest
                    }
                    NavTrace.log("TTS", "compact cue=${cue.key} text=${cue.text}")
                    runCatching { speaker.stop() }
                    runCatching { speaker.speak(cue.text, true) }
                }
        }
    }

    fun detachVoice() {
        voiceJob?.cancel()
        voiceJob = null
        nativeTtsDispatcher?.close()
        nativeTtsDispatcher = null
        speaker = null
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
        planGeneration += 1
        val gen = planGeneration
        planInFlight = true
        pendingPlanCallback = onResult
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

        val startPoi = NaviPoi("我的位置", LatLng(sLat, sLng), "")
        val endPoi = NaviPoi(endName.ifBlank { "终点" }, LatLng(end.lat, end.lng), endUid.orEmpty())
        val started = runCatching {
            instance.setMultipleRouteNaviMode(true)
            instance.calculateDriveRoute(
                startPoi,
                endPoi,
                emptyList(),
                PathPlanningStrategy.DRIVING_MULTIPLE_ROUTES_DEFAULT,
            )
        }.onFailure { err ->
            NavTrace.log("AMAP_ROUTE", "calculateDriveRoute threw ${err.javaClass.simpleName}: ${err.message}")
        }.getOrDefault(false)

        if (!started && gen == planGeneration) {
            planInFlight = false
            pendingPlanCallback = null
            _status.value = "算路失败"
            onResult(false)
        }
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
        planGeneration += 1
        planInFlight = false
        pendingPlanCallback = null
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
        val ok = runCatching {
            AmapNaviCoordinator.enterNavigation(act)
            instance.selectRouteId(selectedId)
            instance.setUseInnerVoice(false, true)
            instance.setCameraInfoUpdateEnabled(true)
            applyBroadcastMode(instance)
            if (startPlan.emulatorSpeedKmh != null) {
                instance.setEmulatorNaviSpeed(startPlan.emulatorSpeedKmh)
            }
            instance.startNavi(startPlan.naviType)
        }.onFailure { err ->
            NavTrace.log("AMAP_NAV", "startNavi threw ${err.javaClass.simpleName}: ${err.message}")
            _status.value = "导航启动失败: ${err.javaClass.simpleName}"
        }.getOrDefault(false)

        if (ok) {
            guideActive = true
            emulatorActive = startPlan.naviType == NaviType.EMULATOR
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
            _state.update { it.copy(navState = NavState.TURN, arrived = false, reroute = false, fullView = false) }
            NavTrace.log(
                "AMAP_NAV",
                "startNavi(type=${startPlan.naviType}, emuSpd=${startPlan.emulatorSpeedKmh}) ok routeId=$selectedId",
            )
        } else {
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

    fun stop() {
        val wasActive = guideActive
        guideActive = false
        emulatorActive = false
        planGeneration += 1
        planInFlight = false
        pendingPlanCallback = null
        _active.value = false
        _carPose.value = NavCarPose()
        _navInterval.value = CruiseEnforcementSnapshot()
        nativeTtsDispatcher?.stopAll()
        runCatching { speaker?.stop() }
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
        detachVoice()
        if (listenerAttached) {
            runCatching { navi?.removeAMapNaviListener(naviListener) }
            listenerAttached = false
        }
        hostActivity = null
    }

    private fun handleRouteSuccess(ids: IntArray?) {
        mainHandler.post {
            if (!shouldConsumeRouteCallback(planInFlight = planInFlight, guideActive = guideActive)) {
                return@post
            }
            val hadPlan = planInFlight
            planInFlight = false
            val instance = navi
            val pathsMap = runCatching { instance?.naviPaths }.getOrNull().orEmpty()
            val orderedIds = ids?.toList()?.filter { pathsMap.containsKey(it) }
                ?.ifEmpty { pathsMap.keys.toList() }
                ?: pathsMap.keys.toList()

            if (orderedIds.isEmpty()) {
                val cb = if (hadPlan) pendingPlanCallback else null
                pendingPlanCallback = null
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
                )
                val geo = extractRouteGeometry(path)
                geometries += geo
                paths += geo.points
            }

            routeIds = orderedIds
            routePaths = paths
            routeGeometries = geometries
            routeReady = paths.isNotEmpty()
            _routeTabs.value = tabs
            _selectedRouteIndex.value = 0
            if (paths.isNotEmpty()) {
                _state.update { it.copy(route = paths[0]) }
                publishRouteGeometry(geometries[0], includeTurnArrow = guideActive)
                runCatching { instance?.selectRouteId(orderedIds[0]) }
            }
            _status.value = "算路成功"
            val cb = if (hadPlan) pendingPlanCallback else null
            pendingPlanCallback = null
            cb?.invoke(routeReady)
            NavTrace.log("AMAP_ROUTE", "success routes=${tabs.size} firstPts=${paths.firstOrNull()?.size ?: 0}")
        }
    }

    private fun handleRouteFailure(code: Int, detail: String?) {
        mainHandler.post {
            if (!shouldConsumeRouteCallback(planInFlight = planInFlight, guideActive = guideActive)) {
                return@post
            }
            val hadPlan = planInFlight
            planInFlight = false
            routeReady = false
            _status.value = "算路失败 code=$code"
            val cb = if (hadPlan) pendingPlanCallback else null
            pendingPlanCallback = null
            cb?.invoke(false)
            NavTrace.log("AMAP_ROUTE", "failure code=$code detail=${detail.orEmpty()}")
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

    private val naviListener = object : AMapNaviListener {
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
            val coord = location.coord ?: return
            val lat = coord.latitude
            val lng = coord.longitude
            if (!lat.isFinite() || !lng.isFinite() || (lat == 0.0 && lng == 0.0)) return
            val spd = location.speed
            if (spd.isFinite() && spd >= 0f) {
                _state.update { it.copy(speedKmh = spd.toInt()) }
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
            if (!BuildConfig.DEBUG || !guideActive) return
            NavTrace.log("AMAP_NAV", "onEndEmulatorNavi")
            _state.update {
                it.copy(
                    navState = NavState.ARRIVED,
                    arrived = true,
                    lanes = emptyList(),
                    camera = null,
                )
            }
            _navInterval.value = CruiseEnforcementSnapshot()
        }

        override fun onArriveDestination() {
            if (!guideActive) return
            _state.update {
                it.copy(
                    navState = NavState.ARRIVED,
                    arrived = true,
                    lanes = emptyList(),
                    camera = null,
                )
            }
            _navInterval.value = CruiseEnforcementSnapshot()
        }

        override fun onCalculateRouteFailure(errorInfo: Int) {
            handleRouteFailure(errorInfo, null)
        }

        override fun onCalculateRouteFailure(result: AMapCalcRouteResult?) {
            handleRouteFailure(result?.errorCode ?: -1, result?.errorDescription)
        }

        override fun onCalculateRouteSuccess(ids: IntArray?) {
            handleRouteSuccess(ids)
        }

        override fun onCalculateRouteSuccess(result: AMapCalcRouteResult?) {
            handleRouteSuccess(result?.routeid)
        }

        override fun onReCalculateRouteForYaw() {
            if (!guideActive) return
            _state.update { it.copy(navState = NavState.REROUTE, reroute = true) }
        }

        override fun onReCalculateRouteForTrafficJam() = Unit

        override fun onArrivedWayPoint(wayID: Int) = Unit

        override fun onGpsOpenStatus(enabled: Boolean) = Unit

        override fun onNaviInfoUpdate(naviInfo: NaviInfo?) {
            if (!guideActive || naviInfo == null) return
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
            val speedKmh = naviInfo.currentSpeed.coerceAtLeast(0)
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
                    speedKmh = if (speedKmh > 0) speedKmh else cur.speedKmh,
                    turn = turn,
                    eta = eta,
                    reroute = false,
                )
            }
        }

        override fun updateCameraInfo(infoArray: Array<out AMapNaviCameraInfo>?) {
            if (!guideActive) return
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
            _state.update { it.copy(camera = nearest) }
        }

        override fun updateIntervalCameraInfo(
            start: AMapNaviCameraInfo?,
            end: AMapNaviCameraInfo?,
            status: Int,
        ) {
            if (!guideActive) return
            val limit = (start?.cameraSpeed?.takeIf { it > 0 }
                ?: end?.cameraSpeed?.takeIf { it > 0 })
            when (status) {
                CarEnterCameraStatus.UNENTER -> {
                    val dist = (start?.cameraDistance ?: 0).coerceAtLeast(0).toDouble()
                    _navInterval.value = CruiseEnforcementSnapshot(
                        interval = IntervalSnapshot(
                            phase = IntervalPhase.APPROACH,
                            distanceToStartM = dist,
                        ),
                        intervalSpeedLimit = limit,
                        intervalAvgVisible = false,
                    )
                }
                CarEnterCameraStatus.ENTER -> {
                    val remain = (end?.intervalRemainDistance?.takeIf { it > 0 }
                        ?: end?.cameraDistance ?: 0).coerceAtLeast(0).toDouble()
                    val avg = (end?.averageSpeed ?: start?.averageSpeed ?: 0).coerceAtLeast(0).toDouble()
                    val total = (end?.distance ?: 0).coerceAtLeast(remain.toInt()).toDouble()
                    val effectiveLen = total.coerceAtLeast(remain)
                    _navInterval.value = CruiseEnforcementSnapshot(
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
                else -> {
                    _navInterval.value = CruiseEnforcementSnapshot()
                }
            }
        }

        override fun onServiceAreaUpdate(infoArray: Array<out AMapServiceAreaInfo>?) = Unit
        override fun showCross(aMapNaviCross: AMapNaviCross?) = Unit
        override fun hideCross() = Unit
        override fun showModeCross(aMapModelCross: AMapModelCross?) = Unit
        override fun hideModeCross() = Unit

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
            if (!guideActive) return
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
            _state.update { it.copy(lanes = emptyList()) }
        }

        override fun notifyParallelRoad(parallelRoadType: Int) = Unit
        override fun OnUpdateTrafficFacility(infos: Array<out AMapNaviTrafficFacilityInfo>?) = Unit
        override fun OnUpdateTrafficFacility(info: AMapNaviTrafficFacilityInfo?) = Unit
        override fun updateAimlessModeStatistics(stat: AimLessModeStat?) = Unit
        override fun updateAimlessModeCongestionInfo(info: AimLessModeCongestionInfo?) = Unit
        override fun onPlayRing(type: Int) = Unit
        override fun onNaviRouteNotify(notifyData: AMapNaviRouteNotifyData?) = Unit
        override fun onGpsSignalWeak(isWeak: Boolean) = Unit
    }

    companion object {
        private const val TAG = "VeloraAmapNav"
        const val DEFAULT_EMULATOR_SPEED_KMH = 80
        const val EMULATOR_MIN_SPEED_KMH = 30
        const val EMULATOR_MAX_SPEED_KMH = 150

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
         * into an idle [AmapNavSource] instance belonging to another Activity.
         */
        internal fun shouldConsumeRouteCallback(
            planInFlight: Boolean,
            guideActive: Boolean,
        ): Boolean = planInFlight || guideActive
    }
}
