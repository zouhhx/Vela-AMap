package com.zouhu.speedlimit.provider.amap

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.amap.api.navi.AMapNavi
import com.amap.api.navi.AimlessModeListener
import com.amap.api.navi.model.AMapNaviTrafficFacilityInfo
import com.amap.api.navi.model.AimLessModeCongestionInfo
import com.amap.api.navi.model.AimLessModeStat
import com.zouhu.speedlimit.data.location.LocationQuality
import com.zouhu.speedlimit.data.map.amap.AmapNaviCoordinator
import com.zouhu.speedlimit.data.map.amap.AmapSdk
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.data.service.ServiceHealth
import com.zouhu.speedlimit.data.service.ServiceStatusSink
import com.zouhu.speedlimit.data.service.ServiceStatusStore
import com.zouhu.speedlimit.domain.model.ConnectionStatus
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.RoadData
import com.zouhu.speedlimit.provider.SpeedLimitProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Cruise speed-camera provider powered by AMap Navi SDK AimlessMode (`startAimlessMode(3)`).
 *
 * Official contract & boundaries:
 *  - Requires network + real moving GPS to trigger callbacks (unverified on real road).
 *  - Mutually exclusive with active turn-by-turn navigation; transitions are serialized by
 *    [AmapNaviCoordinator].
 *  - Emits only electronic-eye / traffic-facility limits (`cameraSpeedLimit`), never filling
 *    `RoadData.speedLimit` (preserves Velora's strict prompt-vs-alert separation).
 */
class AmapCruiseProvider(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
    private val statusSink: ServiceStatusSink = ServiceStatusStore,
) : SpeedLimitProvider {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _road = MutableStateFlow(RoadData())
    private val _status = MutableStateFlow(ConnectionStatus.OFFLINE)

    override val connectionStatus: StateFlow<ConnectionStatus> = _status.asStateFlow()
    override fun observeRoadData(): StateFlow<RoadData> = _road.asStateFlow()

    @Volatile
    private var attachedNavi: AMapNavi? = null
    @Volatile
    private var cruiseActive = false
    @Volatile
    private var closed = false
    @Volatile
    private var lastCameraUpdateMs = 0L
    private var lastTraceSig: String? = null
    private var lastTraceDistM: Int? = null

    private val listener = object : AimlessModeListener {
        override fun onUpdateTrafficFacility(infos: Array<out AMapNaviTrafficFacilityInfo>?) {
            handleFacilities("facility", infos)
        }

        override fun onUpdateAimlessModeElecCameraInfo(cameraInfo: Array<out AMapNaviTrafficFacilityInfo>?) {
            handleFacilities("camera", cameraInfo)
        }

        override fun updateAimlessModeStatistics(stat: AimLessModeStat?) = Unit

        override fun updateAimlessModeCongestionInfo(info: AimLessModeCongestionInfo?) = Unit
    }

    private val coordinatorListener = object : AmapNaviCoordinator.Listener {
        override fun onNavigationEntered() {
            clearCruiseSnapshot()
            if (!closed) {
                statusSink.update { it.copy(cruise = resolveCruiseHealth(AmapSdk.available, AmapNaviCoordinator.AimlessState.PAUSED_BY_NAV)) }
            }
        }

        override fun onAimlessStateChanged(state: AmapNaviCoordinator.AimlessState) {
            if (closed) return
            if (state == AmapNaviCoordinator.AimlessState.PAUSED_BY_NAV ||
                state == AmapNaviCoordinator.AimlessState.STOPPED
            ) {
                clearCruiseSnapshot()
            }
            val health = resolveCruiseHealth(AmapSdk.available, state)
            statusSink.update { it.copy(cruise = health) }
            _status.value = when (state) {
                AmapNaviCoordinator.AimlessState.STARTED -> ConnectionStatus.ONLINE
                AmapNaviCoordinator.AimlessState.FAILED -> ConnectionStatus.OFFLINE
                AmapNaviCoordinator.AimlessState.STOPPED,
                AmapNaviCoordinator.AimlessState.PAUSED_BY_NAV,
                -> if (AmapSdk.available) ConnectionStatus.ONLINE else ConnectionStatus.OFFLINE
            }
        }
    }

    private fun clearCruiseSnapshot() {
        lastCameraUpdateMs = 0L
        lastTraceSig = null
        lastTraceDistM = null
        if (_road.value.isValid || _road.value.cameraAhead || _road.value.cameras.isNotEmpty()) {
            _road.value = RoadData()
        }
    }

    private fun handleFacilities(source: String, raw: Array<out AMapNaviTrafficFacilityInfo>?) {
        if (closed || !cruiseActive || AmapNaviCoordinator.isNavRunning) return
        val now = clock()
        if (raw.isNullOrEmpty()) {
            val hadActiveAlert = _road.value.cameraAhead || _road.value.interval.phase != IntervalPhase.NONE
            logCruiseTrace(source = source, rawFacilities = emptyList(), mapped = null, cleared = source == "camera" && hadActiveAlert)
            // Only clear if an explicit empty camera list arrives from the camera callback.
            if (source == "camera" && hadActiveAlert) {
                _road.value = RoadData(timestampMs = now, isValid = false)
            }
            return
        }
        val rawFacilities = raw.map { info ->
            AmapTrafficFacility(
                broadcastType = info.broadcastType,
                distanceM = info.distance,
                limitSpeedKmh = info.limitSpeed,
                latitude = info.coorY,
                longitude = info.coorX,
            )
        }
        val facilities = rawFacilities.filter { it.distanceM >= 0 }
        val facilitySource = if (source == "camera") {
            AimlessFacilitySource.ELEC_CAMERA
        } else {
            AimlessFacilitySource.TRAFFIC_FACILITY
        }
        val next = AmapMappers.buildAimlessRoadData(facilities, now, facilitySource)
        // Avoid wiping an active camera snapshot with a non-camera facility callback (e.g. tunnel).
        if (source == "facility" && !next.cameraAhead && _road.value.cameraAhead && now - lastCameraUpdateMs < STALE_CAMERA_MS) {
            logCruiseTrace(source = source, rawFacilities = rawFacilities, mapped = next, cleared = false)
            return
        }
        if (next.cameraAhead || next.interval.phase != IntervalPhase.NONE) {
            lastCameraUpdateMs = now
        }
        _road.value = next
        statusSink.update { it.copy(cruise = ServiceHealth.ACTIVE) }
        logCruiseTrace(source = source, rawFacilities = rawFacilities, mapped = next, cleared = false)
    }

    private fun logCruiseTrace(
        source: String,
        rawFacilities: List<AmapTrafficFacility>,
        mapped: RoadData?,
        cleared: Boolean,
    ) {
        val sig = buildCruiseTraceSignature(source, rawFacilities, mapped, cleared)
        val distM = mapped?.takeIf { it.cameraAhead }?.distanceToCameraM?.toInt()
            ?: rawFacilities.firstOrNull()?.distanceM
        if (!shouldLogCruiseTrace(lastTraceSig, lastTraceDistM, sig, distM)) return
        lastTraceSig = sig
        lastTraceDistM = distM
        NavTrace.log(
            "AMAP_CRUISE",
            formatCruiseFacilityTrace(source, rawFacilities, mapped, cleared),
        )
    }

    override fun connect() {
        if (closed) return
        AmapSdk.initialize(appContext)
        if (!AmapSdk.available) {
            _status.value = ConnectionStatus.OFFLINE
            statusSink.update { it.copy(cruise = ServiceHealth.UNCONFIGURED) }
            return
        }
        AmapNaviCoordinator.addListener(coordinatorListener)
        _status.value = ConnectionStatus.ONLINE
        statusSink.update {
            it.copy(
                cruise = if (AmapNaviCoordinator.isAimlessRunning) {
                    ServiceHealth.ACTIVE
                } else {
                    ServiceHealth.IDLE
                },
            )
        }
    }

    override fun disconnect() {
        stopCruise()
        AmapNaviCoordinator.removeListener(coordinatorListener)
        _status.value = ConnectionStatus.OFFLINE
    }

    override fun startCruise() {
        if (closed) return
        if (!AmapSdk.available) {
            AmapSdk.initialize(appContext)
        }
        if (!AmapSdk.available) {
            statusSink.update { it.copy(cruise = ServiceHealth.UNCONFIGURED) }
            return
        }
        AmapNaviCoordinator.addListener(coordinatorListener)
        cruiseActive = true
        if (AmapNaviCoordinator.isNavRunning) {
            clearCruiseSnapshot()
            statusSink.update { it.copy(cruise = ServiceHealth.IDLE) }
        } else {
            statusSink.update { it.copy(cruise = ServiceHealth.CONNECTING) }
        }
        runOnMain {
            if (closed || !cruiseActive) return@runOnMain
            val navi = AmapNaviCoordinator.obtain(appContext)
            if (navi == null) {
                _status.value = ConnectionStatus.OFFLINE
                statusSink.update { it.copy(cruise = ServiceHealth.UNAVAILABLE) }
                return@runOnMain
            }
            if (attachedNavi !== navi) {
                attachedNavi?.let { runCatching { it.removeAimlessModeListener(listener) } }
                runCatching { navi.addAimlessModeListener(listener) }
                attachedNavi = navi
            }
            AmapNaviCoordinator.requestAimlessCruise(appContext, true)
        }
    }

    override fun stopCruise() {
        cruiseActive = false
        clearCruiseSnapshot()
        if (AmapSdk.available) {
            statusSink.update { it.copy(cruise = ServiceHealth.IDLE) }
        }
        runOnMain {
            AmapNaviCoordinator.requestAimlessCruise(appContext, false)
            attachedNavi?.let { runCatching { it.removeAimlessModeListener(listener) } }
            attachedNavi = null
        }
    }

    override fun updateLocation(sample: GpsSample) {
        if (closed) return
        val now = clock()
        if (!sample.hasPosition || !LocationQuality.canFeedRoadData(sample, SystemClock.elapsedRealtimeNanos(), now)) {
            if (_road.value.isValid || _road.value.cameraAhead) {
                _road.value = RoadData()
            }
            return
        }
        // Expire stale AimlessMode cameras if no fresh callback arrived within the window.
        val current = _road.value
        if ((current.cameraAhead || current.interval.phase != IntervalPhase.NONE) &&
            lastCameraUpdateMs > 0L && now - lastCameraUpdateMs > STALE_CAMERA_MS
        ) {
            _road.value = RoadData(timestampMs = now, isValid = false)
        }
    }

    override fun close() {
        closed = true
        AmapNaviCoordinator.removeListener(coordinatorListener)
        stopCruise()
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val STALE_CAMERA_MS = 18_000L
        internal const val CRUISE_TRACE_DISTANCE_STEP_M = 50
        private const val MAX_RAW_FACILITY_LOG_ITEMS = 6

        internal fun buildCruiseTraceSignature(
            source: String,
            raw: List<AmapTrafficFacility>,
            mapped: RoadData?,
            cleared: Boolean,
        ): String {
            val rawSig = raw.take(MAX_RAW_FACILITY_LOG_ITEMS)
                .joinToString(",") { "${it.broadcastType}:${it.limitSpeedKmh}" }
            val mappedSig = mapped?.let { "${it.cameraAhead}/${it.cameraType}/${it.cameraSpeedLimit ?: "-"}" }
                ?: if (cleared) "cleared" else "empty"
            return "$source|${raw.size}|$rawSig|$mappedSig"
        }

        internal fun shouldLogCruiseTrace(
            prevSig: String?,
            prevDistM: Int?,
            nextSig: String,
            nextDistM: Int?,
            distanceStepM: Int = CRUISE_TRACE_DISTANCE_STEP_M,
        ): Boolean {
            if (prevSig == null || prevSig != nextSig) return true
            if (prevDistM == null || nextDistM == null) return prevDistM != nextDistM
            return kotlin.math.abs(nextDistM - prevDistM) >= distanceStepM
        }

        /**
         * Redacted AimlessMode trace line containing raw SDK `type:dist:spd` tuples (zero
         * coordinates) alongside the mapped cruise selection result.
         */
        internal fun formatCruiseFacilityTrace(
            source: String,
            raw: List<AmapTrafficFacility>,
            mapped: RoadData?,
            cleared: Boolean,
        ): String {
            val shown = raw.take(MAX_RAW_FACILITY_LOG_ITEMS)
                .joinToString(",") { "${it.broadcastType}:${it.distanceM}:${it.limitSpeedKmh}" }
            val overflow = if (raw.size > MAX_RAW_FACILITY_LOG_ITEMS) ",+${raw.size - MAX_RAW_FACILITY_LOG_ITEMS}" else ""
            val sel = when {
                mapped != null && mapped.cameraAhead ->
                    "ahead=true/${mapped.cameraType}/${mapped.distanceToCameraM.toInt()}m/${mapped.cameraSpeedLimit ?: "-"}"
                cleared -> "cleared"
                else -> "ahead=false"
            }
            return "src=$source raw=[$shown$overflow] -> $sel"
        }

        internal fun resolveCruiseHealth(
            sdkAvailable: Boolean,
            aimlessState: AmapNaviCoordinator.AimlessState,
        ): ServiceHealth {
            if (!sdkAvailable) return ServiceHealth.UNCONFIGURED
            return when (aimlessState) {
                AmapNaviCoordinator.AimlessState.STARTED -> ServiceHealth.ACTIVE
                AmapNaviCoordinator.AimlessState.FAILED -> ServiceHealth.UNAVAILABLE
                AmapNaviCoordinator.AimlessState.STOPPED,
                AmapNaviCoordinator.AimlessState.PAUSED_BY_NAV,
                -> ServiceHealth.IDLE
            }
        }
    }
}
