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

    private fun handleFacilities(source: String, raw: Array<out AMapNaviTrafficFacilityInfo>?) {
        if (closed || !cruiseActive) return
        val now = clock()
        if (raw.isNullOrEmpty()) {
            // Only clear if an explicit empty camera list arrives from the camera callback.
            if (source == "camera" && _road.value.cameraAhead) {
                _road.value = RoadData(timestampMs = now, isValid = false)
            }
            return
        }
        val facilities = raw.mapNotNull { info ->
            if (info.distance < 0) return@mapNotNull null
            AmapTrafficFacility(
                broadcastType = info.broadcastType,
                distanceM = info.distance,
                limitSpeedKmh = info.limitSpeed,
                latitude = info.coorY,
                longitude = info.coorX,
            )
        }
        val next = AmapMappers.buildAimlessRoadData(facilities, now)
        // Avoid wiping an active camera snapshot with a non-camera facility callback (e.g. tunnel).
        if (source == "facility" && !next.cameraAhead && _road.value.cameraAhead && now - lastCameraUpdateMs < STALE_CAMERA_MS) {
            return
        }
        if (next.cameraAhead) {
            lastCameraUpdateMs = now
        }
        _road.value = next
        statusSink.update { it.copy(cruise = ServiceHealth.ACTIVE) }
        NavTrace.log(
            "AMAP_CRUISE",
            "src=$source count=${facilities.size} ahead=${next.cameraAhead} " +
                "limit=${next.cameraSpeedLimit} dist=${next.distanceToCameraM.toInt()}",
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
        _status.value = ConnectionStatus.ONLINE
        statusSink.update { it.copy(cruise = ServiceHealth.ACTIVE) }
    }

    override fun disconnect() {
        stopCruise()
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
        cruiseActive = true
        _status.value = ConnectionStatus.ONLINE
        statusSink.update { it.copy(cruise = ServiceHealth.ACTIVE) }
        runOnMain {
            if (closed || !cruiseActive) return@runOnMain
            val navi = AmapNaviCoordinator.obtain(appContext) ?: return@runOnMain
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
        _road.value = RoadData()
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
        if (current.cameraAhead && lastCameraUpdateMs > 0L && now - lastCameraUpdateMs > STALE_CAMERA_MS) {
            _road.value = RoadData(timestampMs = now, isValid = false)
        }
    }

    override fun close() {
        closed = true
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
    }
}
