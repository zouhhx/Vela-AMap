package com.zouhu.speedlimit.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zouhu.speedlimit.data.location.LocationStatus
import com.zouhu.speedlimit.data.location.LocationTier
import com.zouhu.speedlimit.data.map.amap.AmapMapStyle
import com.zouhu.speedlimit.data.nav.NavCameraConfig
import com.zouhu.speedlimit.data.service.ServiceStatus
import com.zouhu.speedlimit.data.service.ServiceStatusStore
import com.zouhu.speedlimit.data.settings.AppSettings
import com.zouhu.speedlimit.data.settings.SecretRedaction
import com.zouhu.speedlimit.data.tts.VoiceConfig
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.domain.engine.CruiseEnforcementSnapshot
import com.zouhu.speedlimit.domain.engine.DistanceFormat
import com.zouhu.speedlimit.domain.engine.IntervalEngine
import com.zouhu.speedlimit.domain.engine.OverspeedDetector
import com.zouhu.speedlimit.domain.engine.SpeedFilter
import com.zouhu.speedlimit.domain.model.CameraInfo
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.IntervalSnapshot
import com.zouhu.speedlimit.domain.model.Lane
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.domain.model.RoadData
import com.zouhu.speedlimit.domain.model.TrafficLightInfo
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Show the camera capsule / enable over-speed enforcement this far ahead. */
private const val CAMERA_ALERT_RANGE_M = 800.0

data class CruiseUiState(
    val speedKmh: Int = 0,
    val limit: Int? = null,
    val lanes: List<Lane> = emptyList(),
    val overSpeed: OverSpeedState = OverSpeedState.NORMAL,
    val cameraAhead: Boolean = false,
    val cameraType: CameraType = CameraType.OTHER,
    val cameraDistText: String = "",
    val cameraLabel: String = "",
    /** Limit of the selected camera, not the current road limit. */
    val cameraLimit: Int? = null,
    val trafficLight: TrafficLightInfo? = null,
    val interval: IntervalSnapshot = IntervalSnapshot(),
    /** Enforcement limit of the active interval section (distinct from current road limit). */
    val intervalLimit: Int? = null,
    val intervalAvg: OverSpeedState = OverSpeedState.NORMAL,
    /** False when the active interval section has no valid average speed sample yet. */
    val intervalAvgVisible: Boolean = false,
    val thresholdPct: Int = 10,
    val ttsEnabled: Boolean = true,
    val navVoiceSource: String = VoiceConfig.SOURCE_COMPACT,
    val baiduVoiceMode: String = VoiceConfig.BAIDU_MODE_DETAILED,
    val mimoVoice: String = VoiceConfig.MIMO_VOICE_DEFAULT,
    val keepScreenOn: Boolean = true,
    val mapTrafficEnabled: Boolean = false,
    val navCameraHeight: String = NavCameraConfig.MODE_AUTO,
    val appearanceMode: String = ThemePolicy.MODE_SYSTEM,
    val mapStyle: String = AmapMapStyle.STYLE_VELORA,
    /** Any usable position: the map may show. */
    val hasPosition: Boolean = false,
    /** Current link-accurate position: limit / lanes / camera / light may show. */
    val showCruiseData: Boolean = false,
    /** Live satellite speed: the gauge may render. */
    val showSpeed: Boolean = false,
    val locationTier: LocationTier = LocationTier.NONE,
    /** Horizontal accuracy in metres, 0 when unknown. Sizes the map follow deadband. */
    val locationAccuracyM: Float = 0f,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    /** Map/navi/search AK for static-image fallback only; redacted in [toString]. */
    val mapAk: String = "",
    /** AMap cruise service health for Settings status display. */
    val serviceStatus: ServiceStatus = ServiceStatus(),
    /** Live cruise enforcement snapshot shared with NavHud. */
    val navEnforcement: CruiseEnforcementSnapshot = CruiseEnforcementSnapshot(),
    /** Active nearby cameras (GCJ-02 coordinates when available) for expanded map display. */
    val cameras: List<CameraInfo> = emptyList(),
) {
    override fun toString(): String =
        "CruiseUiState(speedKmh=$speedKmh, limit=$limit, overSpeed=$overSpeed, " +
            "cameraAhead=$cameraAhead, tier=$locationTier, showSpeed=$showSpeed, " +
            "mapAk=${SecretRedaction.mask(mapAk)})"
}

@OptIn(ExperimentalCoroutinesApi::class)
class CruiseViewModel(app: Application) : AndroidViewModel(app) {
    private val settingsRepo = AppGraph.settingsRepository(app)
    private val locationRepo = AppGraph.locationRepository(app)
    private val _state = MutableStateFlow(CruiseUiState())
    val state: StateFlow<CruiseUiState> = _state
    private val _navActive = MutableStateFlow(false)

    /** Navigation arbitration: while nav is active, home cruise capsules are suppressed. */
    fun setNavActive(v: Boolean) {
        _navActive.value = v
    }

    init {
        viewModelScope.launch {
            val roadFlow = AppGraph.providerFlow.flatMapLatest { it.observeRoadData() }
            val settingsAndService = combine(
                settingsRepo.settings,
                ServiceStatusStore.state,
            ) { settings, service -> settings to service }
            combine(
                roadFlow,
                locationRepo.latest,
                locationRepo.status,
                settingsAndService,
                _navActive,
            ) { road, gps, status, settingsAndStatus, navActive ->
                build(
                    road,
                    gps,
                    status,
                    settingsAndStatus.first,
                    navActive,
                    settingsAndStatus.second,
                )
            }
                .flowOn(Dispatchers.Default)
                .distinctUntilChanged()
                .collect { next ->
                    _state.value = next
                }
        }
        AppGraph.attachUi(app)
    }

    private fun build(
        road: RoadData,
        gps: GpsSample,
        status: LocationStatus,
        settings: AppSettings,
        navActive: Boolean,
        serviceStatus: ServiceStatus,
    ): CruiseUiState = buildCruiseUiState(
        road = road,
        gps = gps,
        status = status,
        settings = settings,
        navActive = navActive,
        serviceStatus = serviceStatus,
    )

    fun setThreshold(v: Int) { viewModelScope.launch { settingsRepo.setThreshold(v) } }
    fun setTtsEnabled(v: Boolean) { viewModelScope.launch { settingsRepo.setTtsEnabled(v) } }
    fun setKeepScreenOn(v: Boolean) { viewModelScope.launch { settingsRepo.setKeepScreenOn(v) } }
    fun setMapTrafficEnabled(v: Boolean) { viewModelScope.launch { settingsRepo.setMapTrafficEnabled(v) } }
    fun setNavCameraHeight(v: String) { viewModelScope.launch { settingsRepo.setNavCameraHeight(v) } }
    fun setAppearanceMode(v: String) { viewModelScope.launch { settingsRepo.setAppearanceMode(v) } }
    fun setMapStyle(v: String) { viewModelScope.launch { settingsRepo.setMapStyle(v) } }
    fun setDirectAk(v: String) { viewModelScope.launch { settingsRepo.setDirectAk(v) } }
    fun setServerSk(v: String) { viewModelScope.launch { settingsRepo.setServerSk(v) } }
    fun setMimoKey(v: String) { viewModelScope.launch { settingsRepo.setMimoKey(v) } }
    fun setMapAk(v: String) { viewModelScope.launch { settingsRepo.setMapAk(v) } }

    fun resetDirectAk() { viewModelScope.launch { settingsRepo.resetDirectAk() } }
    fun resetServerSk() { viewModelScope.launch { settingsRepo.resetServerSk() } }
    fun resetMimoKey() { viewModelScope.launch { settingsRepo.resetMimoKey() } }
    fun resetMapAk() { viewModelScope.launch { settingsRepo.resetMapAk() } }

    override fun onCleared() {
        AppGraph.detachUi()
        super.onCleared()
    }
}

/** True when home cruise severe visual warning (full-screen red edge glow) should be active. */
internal fun isCruiseSevereAlertActive(state: CruiseUiState): Boolean =
    state.overSpeed == OverSpeedState.SEVERE ||
        (state.intervalAvgVisible && state.intervalAvg == OverSpeedState.SEVERE)

/**
 * Pure home-cruise UI state builder.
 *
 * Strictly separates informational road speed limit (`limit`) from enforcement alerting
 * (`overSpeed`): road limit is display-only and never drives red/flash/beep alerting.
 * Overspeed alerting relies solely on the active camera or interval section's own limit.
 */
internal fun buildCruiseUiState(
    road: RoadData,
    gps: GpsSample,
    status: LocationStatus,
    settings: AppSettings,
    navActive: Boolean,
    serviceStatus: ServiceStatus,
): CruiseUiState {
    // Road data is withheld unless the position is current and link-accurate: a 500 m
    // network fix would otherwise produce a confident speed limit for the wrong road.
    val roadUsable = status.cruiseData && !navActive
    val speed = if (status.speed) SpeedFilter.filter(gps.speedKmh) else 0.0
    val limit = if (status.cruiseData) road.speedLimit?.takeIf { it > 0 } else null
    val th = settings.thresholdPct
    val intervalPhase = if (status.cruiseData) road.interval.phase else IntervalPhase.NONE
    // The interval section is its own state machine. Do not let the nearest camera
    // type decide whether the section UI exists: a normal speed camera can be
    // closer than the interval endpoint and used to hide the average circle.
    val inside = intervalPhase == IntervalPhase.INSIDE
    val approaching = intervalPhase == IntervalPhase.APPROACH
    val approachingNear = approaching && road.interval.distanceToStartM <= CAMERA_ALERT_RANGE_M
    // The interval average uses the interval section's own enforcement limit,
    // not the current road limit and not a nearby point camera's limit.
    val intervalLimit = if (intervalPhase != IntervalPhase.NONE) {
        road.intervalSpeedLimit?.takeIf { it > 0 }
    } else {
        null
    }
    // Only surface a camera when it is actually close. Inside an interval section
    // the section UI stays visible even if the next camera is farther away.
    val cameraNear = status.cruiseData && road.cameraAhead &&
        road.distanceToCameraM <= CAMERA_ALERT_RANGE_M
    val cameraAhead = (cameraNear || inside || approachingNear) && roadUsable
    // Derive camera type, limit, label and distance from one atomic alert source so a
    // nearby point camera's limit/icon never mixes into an interval capsule and a far
    // interval APPROACH (> 800 m) never hijacks a closer point-camera alert.
    val displayCameraType: CameraType
    val cameraLimit: Int?
    val label: String
    val distText: String
    when {
        inside && roadUsable -> {
            val hasLength = road.interval.lengthM > 1.0
            val remainingM = road.interval.remainingM.coerceAtLeast(0.0)
            displayCameraType = CameraType.INTERVAL
            cameraLimit = intervalLimit
            label = if (hasLength && remainingM <= com.zouhu.speedlimit.domain.engine.NavAlertResolver.INTERVAL_END_APPROACH_M) {
                "区间测速结束"
            } else {
                "区间测速"
            }
            distText = if (hasLength) DistanceFormat.format(remainingM) else ""
        }
        !cameraAhead -> {
            displayCameraType = CameraType.OTHER
            cameraLimit = null
            label = ""
            distText = ""
        }
        approachingNear && (!cameraNear || road.cameraType == CameraType.INTERVAL) -> {
            displayCameraType = CameraType.INTERVAL
            cameraLimit = intervalLimit
            label = "进入区间测速"
            distText = DistanceFormat.format(road.interval.distanceToStartM)
        }
        else -> {
            displayCameraType = road.cameraType
            cameraLimit = road.cameraSpeedLimit?.takeIf { it > 0 }
            label = if (road.cameraType == CameraType.INTERVAL) "区间测速结束" else "测速拍照"
            distText = DistanceFormat.format(road.distanceToCameraM)
        }
    }
    // Clear separation of prompt vs alert: road speed limit never participates in overspeed
    // coloring/flashing/beep. Alerting uses strictly the active camera or interval's own limit.
    val over = if (!cameraAhead) {
        OverSpeedState.NORMAL
    } else {
        OverspeedDetector.classify(
            speedKmh = speed,
            limit = cameraLimit,
            cameraAhead = true,
            intervalPhase = intervalPhase,
            thresholdPct = th,
        )
    }
    val avg = IntervalEngine.averageState(road.interval.avgKmh, intervalLimit, th)
    val avgVisible = inside && IntervalEngine.hasReliableAverage(road.interval)
    val navEnforcement = if (status.cruiseData) {
        CruiseEnforcementSnapshot(
            roadSpeedLimit = road.speedLimit?.takeIf { it > 0 },
            cameraAhead = cameraNear,
            cameraType = if (cameraNear) road.cameraType else CameraType.OTHER,
            cameraDistanceM = if (cameraNear) road.distanceToCameraM else 0.0,
            cameraSpeedLimit = if (cameraNear) road.cameraSpeedLimit?.takeIf { it > 0 } else null,
            interval = road.interval,
            intervalSpeedLimit = intervalLimit,
            intervalAvgVisible = avgVisible,
        )
    } else {
        CruiseEnforcementSnapshot()
    }
    return CruiseUiState(
        speedKmh = speed.roundToInt(),
        limit = limit,
        lanes = if (roadUsable) road.lanes else emptyList(),
        overSpeed = over,
        cameraAhead = cameraAhead,
        cameraType = displayCameraType,
        cameraDistText = distText,
        cameraLabel = label,
        cameraLimit = cameraLimit,
        trafficLight = if (roadUsable) road.trafficLight else null,
        interval = if (status.cruiseData) road.interval else IntervalSnapshot(),
        intervalLimit = intervalLimit,
        intervalAvg = avg,
        intervalAvgVisible = avgVisible,
        thresholdPct = th,
        ttsEnabled = settings.ttsEnabled,
        navVoiceSource = settings.navVoiceSource,
        baiduVoiceMode = settings.baiduVoiceMode,
        mimoVoice = settings.mimoVoice,
        keepScreenOn = settings.keepScreenOn,
        mapTrafficEnabled = settings.mapTrafficEnabled,
        navCameraHeight = settings.navCameraHeight,
        appearanceMode = settings.appearanceMode,
        mapStyle = settings.mapStyle,
        hasPosition = status.hasPosition,
        showCruiseData = status.cruiseData,
        showSpeed = status.speed,
        locationTier = status.tier,
        locationAccuracyM = status.accuracyM ?: 0f,
        latitude = gps.latitude,
        longitude = gps.longitude,
        mapAk = settings.mapAk,
        serviceStatus = serviceStatus,
        navEnforcement = navEnforcement,
        cameras = if (status.cruiseData) road.cameras else emptyList(),
    )
}
