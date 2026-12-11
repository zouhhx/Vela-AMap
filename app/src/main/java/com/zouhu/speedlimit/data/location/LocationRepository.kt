package com.zouhu.speedlimit.data.location

import android.content.Context
import android.os.SystemClock
import com.zouhu.speedlimit.domain.engine.SpeedFilter
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.LocationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * What the UI and the data providers are allowed to use right now.
 *
 * There is deliberately no "unknown" wording anywhere: the app expresses this state by
 * rendering less (no gauge, no limit) or nothing (blank map) instead of a label.
 */
data class LocationStatus(
    val tier: LocationTier = LocationTier.NONE,
    /** Any usable position → the map may show. */
    val hasPosition: Boolean = false,
    /** Current, link-accurate position → limit / camera / lights may show. */
    val cruiseData: Boolean = false,
    /** Live satellite speed → the speedometer may render. */
    val speed: Boolean = false,
    val ageMs: Long = 0L,
    val accuracyM: Float? = null,
    val source: LocationSource = LocationSource.UNKNOWN,
)

/**
 * Pure owner-set reference counter so independent callers (CruiseService, AccelActivity) can
 * share one LocationRepository without tearing down each other's GPS listeners or leaking on exit.
 */
internal class LocationOwnerGate {
    private val owners = LinkedHashSet<String>()

    /** Returns true when transitioning from 0 -> 1 active owners. */
    fun acquire(owner: String): Boolean {
        val wasEmpty = owners.isEmpty()
        owners.add(owner)
        return wasEmpty && owners.isNotEmpty()
    }

    /** Returns true when transitioning from 1 -> 0 active owners. */
    fun release(owner: String): Boolean {
        val removed = owners.remove(owner)
        return removed && owners.isEmpty()
    }

    val isActive: Boolean get() = owners.isNotEmpty()
    val count: Int get() = owners.size
}

class LocationRepository(context: Context) {
    private val source = MultiSourceLocationSource(context.applicationContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var statusJob: Job? = null

    private val _latest = MutableStateFlow(GpsSample())
    val latest: StateFlow<GpsSample> = _latest

    private val _status = MutableStateFlow(LocationStatus())
    val status: StateFlow<LocationStatus> = _status

    val filteredSpeedKmh: Double
        get() = SpeedFilter.filter(_latest.value.speedKmh)

    private val stateLock = Any()
    private val ownerGate = LocationOwnerGate()
    private var runGeneration = 0

    // A capability that just dropped stays true briefly, so a two-second bridge shadow
    // cannot make the gauge blink out and back in. Recovery is immediate.
    private var mapHoldUntil = 0L
    private var dataHoldUntil = 0L
    private var speedHoldUntil = 0L

    /** Register an active owner and start location updates if not already running. */
    fun acquire(owner: String) {
        synchronized(stateLock) {
            ownerGate.acquire(owner)
            if (job?.isActive == true) return
            val gen = ++runGeneration
            job = scope.launch {
                source.samples().collect { sample ->
                    synchronized(stateLock) {
                        if (gen == runGeneration) _latest.value = sample
                    }
                }
            }
            statusJob = scope.launch {
                while (isActive) {
                    tick(gen)
                    delay(STATUS_TICK_MS)
                }
            }
        }
    }

    /** Unregister an owner; stops location listeners only once the last owner releases. */
    fun release(owner: String) {
        synchronized(stateLock) {
            if (!ownerGate.release(owner)) return
            stopLocked()
        }
    }

    fun start() = acquire(OWNER_DEFAULT)

    /** Coarse→fine upgrade: the running flow adds the listeners it previously skipped. */
    fun refreshPermissions() {
        source.refreshPermissions()
    }

    fun stop() = release(OWNER_DEFAULT)

    private fun stopLocked() {
        runGeneration++
        job?.cancel()
        job = null
        statusJob?.cancel()
        statusJob = null
        _latest.value = GpsSample()
        mapHoldUntil = 0L
        dataHoldUntil = 0L
        speedHoldUntil = 0L
        _status.value = LocationStatus()
    }

    private fun tick(gen: Int) {
        synchronized(stateLock) {
            if (gen != runGeneration) return
            val nowElapsed = SystemClock.elapsedRealtimeNanos()
            val nowWall = System.currentTimeMillis()
            val sample = _latest.value

            mapHoldUntil = hold(mapHoldUntil, LocationQuality.canShowMap(sample, nowElapsed, nowWall), nowElapsed)
            dataHoldUntil = hold(dataHoldUntil, LocationQuality.canFeedRoadData(sample, nowElapsed, nowWall), nowElapsed)
            speedHoldUntil = hold(speedHoldUntil, LocationQuality.canShowSpeed(sample, nowElapsed, nowWall), nowElapsed)

            val next = LocationStatus(
                tier = LocationQuality.tierOf(sample, nowElapsed, nowWall),
                hasPosition = nowElapsed < mapHoldUntil,
                cruiseData = nowElapsed < dataHoldUntil,
                speed = nowElapsed < speedHoldUntil,
                ageMs = LocationQuality.ageMs(sample, nowElapsed, nowWall),
                // Quantize the map-follow deadband input; raw fused accuracy wobbles every
                // sample and was invalidating the UI state at 1–2 Hz for no visible reason.
                accuracyM = LocationQuality.accuracyOf(sample)
                    ?.let { ((it / 5f).roundToInt() * 5).toFloat() },
                source = sample.source,
            )
            // ageMs advances every tick by design; it must not be the only reason to
            // publish a new status (and wake every downstream combine).
            if (next.copy(ageMs = 0L) != _status.value.copy(ageMs = 0L)) {
                _status.value = next
            }
        }
    }

    private fun hold(until: Long, raw: Boolean, nowElapsed: Long): Long = when {
        raw -> nowElapsed + HOLD_NANOS
        until > nowElapsed -> until
        else -> 0L
    }

    companion object {
        const val OWNER_DEFAULT = "default"
        const val OWNER_SERVICE = "cruise_service"
        const val OWNER_ACCEL = "accel_activity"
        private const val STATUS_TICK_MS = 500L

        /** 2.5 s expressed in elapsedRealtimeNanos. */
        private const val HOLD_NANOS = 2_500_000_000L
    }
}
